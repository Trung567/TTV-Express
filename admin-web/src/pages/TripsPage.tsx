import React, { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  Clock,
  Edit3,
  Eye,
  Plus,
  Save,
  Search,
  Trash2
} from 'lucide-react';
import { api, getApiError } from '../lib/api';
import {
  addMinutesToHHMM,
  diffMinutesFromBase,
  formatCurrency,
  formatDateTime,
  toDateTimeLocal,
  TRIP_STATUS_META
} from '../lib/format';
import type { Bus, RouteItem, RouteStop, TripItem, TripSeatDetail, User } from '../types';
import { AppSeatMap } from '../components/AppSeatMap';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

interface StopTimeRow {
  id: number;
  stop_order: number;
  stop_name: string;
  address: string;
  hhmm: string;
  estimated_offset_minutes: number;
  pickup_allowed: boolean;
  dropoff_allowed: boolean;
}

function computeArrivalLocal(departureLocal: string, durationMinutes: number): string {
  if (!departureLocal) return '';
  const dep = new Date(departureLocal);
  if (Number.isNaN(dep.getTime())) return '';
  const arr = new Date(dep.getTime() + Number(durationMinutes || 90) * 60000);
  return toDateTimeLocal(arr.toISOString());
}

export const TripsPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [trips, setTrips] = useState<TripItem[]>([]);
  const [routes, setRoutes] = useState<RouteItem[]>([]);
  const [buses, setBuses] = useState<Bus[]>([]);
  const [drivers, setDrivers] = useState<User[]>([]);
  const [assistants, setAssistants] = useState<User[]>([]);
  const [loading, setLoading] = useState(true);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  // Filters & Pagination
  const [dateFilter, setDateFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [classFilter, setClassFilter] = useState('ALL');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);

  // Modals
  const [createOpen, setCreateOpen] = useState(false);
  const [editTrip, setEditTrip] = useState<TripItem | null>(null);
  const [seatModalTripId, setSeatModalTripId] = useState<number | null>(null);
  const [detailTab, setDetailTab] = useState<'seats' | 'stops'>('seats');
  const [seatDetail, setSeatDetail] = useState<{
    trip: TripItem;
    seats: TripSeatDetail[];
    stops: RouteStop[];
    passengers: Array<{
      booking_id: number;
      booking_code: string;
      passenger_name: string;
      passenger_phone: string;
      seat_codes: string[];
      pickup_stop: string;
      dropoff_stop: string;
      is_picked_up: boolean;
      is_dropped_off: boolean;
    }>;
  } | null>(null);
  const [stopTimeRows, setStopTimeRows] = useState<StopTimeRow[]>([]);
  const [savingStops, setSavingStops] = useState(false);

  // Create form (bắt buộc 1 Tài xế + 1 Phụ xe, có Giờ đến dự kiến)
  const [form, setForm] = useState({
    route_id: '',
    bus_id: '',
    driver_id: '',
    assistant_id: '',
    bus_class: 'THUONG',
    departure_time: '2026-12-13T08:00',
    arrival_time: '2026-12-13T09:30',
    price: '',
    force: false
  });

  // Edit form
  const [editForm, setEditForm] = useState({
    bus_id: '',
    driver_id: '',
    assistant_id: '',
    price: '',
    departure_time: '',
    arrival_time: '',
    status: 'DA_NHAN',
    cancellation_reason: ''
  });

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const loadMeta = async () => {
    const [rRes, bRes, uRes] = await Promise.all([
      api.get('/admin/routes'),
      api.get('/admin/buses'),
      api.get('/admin/users')
    ]);
    const rList: RouteItem[] = rRes.data.data || [];
    const bList: Bus[] = bRes.data.data || [];
    const uList: User[] = uRes.data.data || [];
    const activeDrivers = uList.filter((u) => u.role === 'TAI_XE' && u.is_active);
    const activeAssistants = uList.filter((u) => u.role === 'PHU_XE' && u.is_active);
    setRoutes(rList);
    setBuses(bList);
    setDrivers(activeDrivers);
    setAssistants(activeAssistants);

    const assignDriver = searchParams.get('assign_driver');
    const assignAssistant = searchParams.get('assign_assistant');
    const assignDate = searchParams.get('date');

    if (rList.length > 0) {
      const defRoute = rList[0];
      const defDriver = assignDriver || (activeDrivers[0] ? String(activeDrivers[0].id) : '');
      const defAssistant = assignAssistant || (activeAssistants[0] ? String(activeAssistants[0].id) : '');
      const defBus = bList.find((b) => b.status === 'ACTIVE') ? String(bList.find((b) => b.status === 'ACTIVE')!.id) : (bList[0] ? String(bList[0].id) : '');
      const depStr = assignDate ? `${assignDate}T08:00` : '2026-12-13T08:00';
      const arrStr = computeArrivalLocal(depStr, defRoute.estimated_duration_minutes);

      setForm((f) => ({
        ...f,
        route_id: f.route_id || String(defRoute.id),
        bus_id: f.bus_id || defBus,
        driver_id: assignDriver || f.driver_id || defDriver,
        assistant_id: assignAssistant || f.assistant_id || defAssistant,
        departure_time: assignDate ? depStr : f.departure_time,
        arrival_time: assignDate ? arrStr : (f.arrival_time || arrStr)
      }));

      if (assignDriver || assignAssistant) {
        setCreateOpen(true);
        setSearchParams({}, { replace: true });
      }
    }
  };

  const loadTrips = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/trips', {
        params: {
          date: dateFilter || undefined,
          status: statusFilter,
          bus_class: classFilter,
          search: search || undefined
        }
      });
      setTrips(res.data.data || []);
      setPage(1);
    } catch (err) {
      showToast('error', getApiError(err, 'Không thể tải danh sách chuyến.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadMeta().catch(() => {});
  }, []);

  useEffect(() => {
    loadTrips();
  }, [dateFilter, statusFilter, classFilter]);

  const handleRouteOrDepChange = (nextRouteId: string, nextDep: string) => {
    const r = routes.find((x) => String(x.id) === nextRouteId);
    const arr = computeArrivalLocal(nextDep, r?.estimated_duration_minutes || 90);
    setForm((f) => ({ ...f, route_id: nextRouteId, departure_time: nextDep, arrival_time: arr }));
  };

  const openSeats = async (tripId: number, tab: 'seats' | 'stops' = 'seats') => {
    setSeatModalTripId(tripId);
    setDetailTab(tab);
    setSeatDetail(null);
    try {
      const res = await api.get(`/admin/trips/${tripId}/seats`);
      const payload = res.data.data;
      setSeatDetail(payload);
      const depIso: string = payload.trip.departure_time;
      const rows: StopTimeRow[] = (payload.stops || []).map((s: RouteStop) => ({
        id: s.id,
        stop_order: s.stop_order,
        stop_name: s.stop_name,
        address: s.address,
        estimated_offset_minutes: s.estimated_offset_minutes,
        hhmm: addMinutesToHHMM(depIso, s.estimated_offset_minutes),
        pickup_allowed: s.pickup_allowed,
        dropoff_allowed: s.dropoff_allowed
      }));
      setStopTimeRows(rows);
    } catch (err) {
      showToast('error', getApiError(err, 'Không tải được chi tiết chuyến xe.'));
    }
  };

  const handleSaveTripStopTimes = async () => {
    if (!seatDetail) return;
    setSavingStops(true);
    try {
      await api.put(`/admin/routes/${seatDetail.trip.route_id}/stops-times`, {
        stops: stopTimeRows.map((r) => ({
          id: r.id,
          estimated_offset_minutes: r.estimated_offset_minutes,
          pickup_allowed: r.pickup_allowed,
          dropoff_allowed: r.dropoff_allowed
        }))
      });
      showToast('success', 'Đã lưu thời gian từng điểm đón / trả và đồng bộ lên App.');
      openSeats(seatDetail.trip.id, 'stops');
      loadTrips();
    } catch (err) {
      showToast('error', getApiError(err, 'Lỗi khi lưu thời gian điểm dừng.'));
    } finally {
      setSavingStops(false);
    }
  };

  const handleCreateTrip = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.driver_id || !form.assistant_id) {
      showToast('error', 'Bắt buộc phân công đủ 1 Tài xế và 1 Phụ xe cho chuyến.');
      return;
    }
    if (!form.arrival_time || new Date(form.arrival_time) <= new Date(form.departure_time)) {
      showToast('error', 'Giờ đến dự kiến phải sau giờ khởi hành.');
      return;
    }
    try {
      await api.post('/admin/trips', {
        route_id: Number(form.route_id),
        bus_id: Number(form.bus_id),
        driver_id: Number(form.driver_id),
        assistant_id: Number(form.assistant_id),
        bus_class: form.bus_class,
        departure_time: form.departure_time,
        arrival_time: form.arrival_time,
        price: form.price ? Number(form.price) : undefined,
        force: form.force
      });
      setCreateOpen(false);
      showToast('success', 'Đã phân công chuyến xe (Tài xế & Phụ xe mặc định nhận chuyến luôn).');
      loadTrips();
    } catch (err) {
      showToast('error', getApiError(err, 'Lỗi khi tạo chuyến xe.'));
    }
  };

  const startEdit = (t: TripItem) => {
    setEditTrip(t);
    setEditForm({
      bus_id: String(t.bus_id),
      driver_id: t.driver_id ? String(t.driver_id) : (drivers[0] ? String(drivers[0].id) : ''),
      assistant_id: t.assistant_id ? String(t.assistant_id) : (assistants[0] ? String(assistants[0].id) : ''),
      price: String(t.price),
      departure_time: toDateTimeLocal(t.departure_time),
      arrival_time: toDateTimeLocal(t.arrival_time),
      status: t.status === 'CHO_NHAN' ? 'DA_NHAN' : t.status,
      cancellation_reason: t.cancellation_reason || ''
    });
  };

  const handleSaveEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editTrip) return;
    if (!editForm.driver_id || !editForm.assistant_id) {
      showToast('error', 'Mỗi chuyến xe bắt buộc phải có 1 Tài xế và 1 Phụ xe.');
      return;
    }
    try {
      await api.put(`/admin/trips/${editTrip.id}`, {
        bus_id: Number(editForm.bus_id),
        driver_id: Number(editForm.driver_id),
        assistant_id: Number(editForm.assistant_id),
        price: Number(editForm.price),
        departure_time: editForm.departure_time,
        arrival_time: editForm.arrival_time,
        status: editForm.status,
        cancellation_reason: editForm.cancellation_reason
      });
      setEditTrip(null);
      showToast('success', 'Đã cập nhật điều phối chuyến xe.');
      loadTrips();
    } catch (err) {
      showToast('error', getApiError(err, 'Lỗi khi cập nhật chuyến.'));
    }
  };

  const handleDeleteTrip = async (t: TripItem) => {
    if (!window.confirm(`Xóa chuyến ${t.trip_code} (${t.route_name})?`)) return;
    try {
      await api.delete(`/admin/trips/${t.id}`);
      showToast('success', `Đã xóa chuyến ${t.trip_code}.`);
      loadTrips();
    } catch (err) {
      showToast('error', getApiError(err, 'Không thể xóa chuyến xe.'));
    }
  };

  const handlePassengerStatus = async (bookingId: number, status: string) => {
    try {
      await api.put(`/admin/bookings/${bookingId}/passenger-status`, { status });
      showToast('success', 'Đã cập nhật trạng thái soát vé.');
      if (seatModalTripId) openSeats(seatModalTripId, 'seats');
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const pagedTrips = paginate(trips, page, 10);

  return (
    <div>
      <PageHeader
        title="Điều phối Chuyến xe"
        actions={
          <button
            onClick={() => setCreateOpen(true)}
            className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white shadow-sm transition hover:bg-[#a60c25]"
          >
            <Plus className="h-4 w-4" />
            Phân công chuyến mới
          </button>
        }
      />

      {/* Filter bar */}
      <div className="mb-5 grid gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs sm:grid-cols-2 lg:grid-cols-5">
        <div className="relative lg:col-span-2">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && loadTrips()}
            placeholder="Tìm mã chuyến, tuyến, biển số, tài xế..."
            className="w-full rounded-xl border border-slate-200 bg-slate-50 py-2 pl-9 pr-3 text-sm outline-none focus:border-[#C8102E] focus:bg-white"
          />
        </div>
        <input
          type="date"
          value={dateFilter}
          onChange={(e) => setDateFilter(e.target.value)}
          className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm outline-none focus:border-[#C8102E] focus:bg-white"
        />
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm outline-none focus:border-[#C8102E] focus:bg-white"
        >
          <option value="ALL">Tất cả trạng thái</option>
          <option value="DA_NHAN">Đã phân công (Sắp chạy)</option>
          <option value="DANG_CHAY">Đang chạy</option>
          <option value="HOAN_THANH">Hoàn thành</option>
          <option value="HUY">Đã hủy</option>
        </select>
        <div className="flex gap-2">
          <select
            value={classFilter}
            onChange={(e) => setClassFilter(e.target.value)}
            className="flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm outline-none focus:border-[#C8102E] focus:bg-white"
          >
            <option value="ALL">Mọi hạng xe</option>
            <option value="THUONG">Thường (40 chỗ)</option>
            <option value="VIP">VIP (30 chỗ)</option>
          </select>
          <button
            onClick={loadTrips}
            className="rounded-xl bg-slate-900 px-3.5 text-xs font-bold text-white hover:bg-slate-800"
          >
            Lọc
          </button>
        </div>
      </div>

      {/* Trips Table (10 per page) */}
      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs font-bold uppercase text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Mã chuyến & Giờ</th>
                <th className="px-4 py-3.5">Tuyến & Hạng xe</th>
                <th className="px-4 py-3.5">Xe & Nhân sự</th>
                <th className="px-4 py-3.5">Lấp đầy ghế</th>
                <th className="px-4 py-3.5">Giá vé</th>
                <th className="px-4 py-3.5">Trạng thái</th>
                <th className="px-4 py-3.5 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr><td colSpan={7} className="px-4 py-10 text-center text-slate-400">Đang tải chuyến xe...</td></tr>
              ) : pagedTrips.length === 0 ? (
                <tr><td colSpan={7} className="px-4 py-10 text-center text-slate-400">Không có chuyến xe phù hợp bộ lọc.</td></tr>
              ) : (
                pagedTrips.map((t) => {
                  const st = TRIP_STATUS_META[t.status] || TRIP_STATUS_META.DA_NHAN;
                  const pct = t.seat_capacity ? Math.round((t.booked_seats / t.seat_capacity) * 100) : 0;
                  return (
                    <tr key={t.id} className="hover:bg-slate-50/80">
                      <td className="px-4 py-3.5">
                        <div className="font-mono text-xs font-bold text-slate-900">{t.trip_code}</div>
                        <div className="mt-0.5 text-xs font-semibold text-[#C8102E]">{formatDateTime(t.departure_time)}</div>
                        <div className="text-[11px] text-slate-400">Đến dự kiến: {addMinutesToHHMM(t.arrival_time, 0)}</div>
                      </td>
                      <td className="px-4 py-3.5">
                        <div className="font-bold text-slate-900">{t.route_name}</div>
                        <div className="mt-0.5">
                          <Badge className={t.bus_class === 'VIP' ? 'border-amber-200 bg-amber-50 text-amber-700' : 'border-slate-200 bg-slate-100 text-slate-600'}>
                            {t.bus_class === 'VIP' ? 'VIP 30 chỗ' : 'Thường 40 chỗ'}
                          </Badge>
                        </div>
                      </td>
                      <td className="px-4 py-3.5 text-xs">
                        <div className="font-bold text-slate-800">{t.plate_number}</div>
                        <div className="text-slate-500">TX: <strong className="text-slate-700">{t.driver_name || '—'}</strong></div>
                        <div className="text-slate-500">PX: <strong className="text-slate-700">{t.assistant_name || '—'}</strong></div>
                      </td>
                      <td className="px-4 py-3.5">
                        <div className="flex items-center gap-2 text-xs font-bold text-slate-800">
                          <span>{t.booked_seats}/{t.seat_capacity}</span>
                          {t.holding_seats > 0 && <span className="text-amber-600">(+{t.holding_seats} giữ)</span>}
                        </div>
                        <div className="mt-1.5 h-1.5 w-24 overflow-hidden rounded-full bg-slate-100">
                          <div className="h-full rounded-full bg-[#C8102E]" style={{ width: `${pct}%` }} />
                        </div>
                      </td>
                      <td className="px-4 py-3.5 font-bold text-slate-900">{formatCurrency(t.price)}</td>
                      <td className="px-4 py-3.5">
                        <Badge className={st.cls}>{st.label}</Badge>
                      </td>
                      <td className="px-4 py-3.5 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            onClick={() => openSeats(t.id, 'seats')}
                            title="Sơ đồ ghế & Hành khách"
                            className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-[#C8102E] hover:text-[#C8102E]"
                          >
                            <Eye className="h-4 w-4" />
                          </button>
                          <button
                            onClick={() => openSeats(t.id, 'stops')}
                            title="Chỉnh sửa thời gian điểm đón / trả"
                            className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-amber-500 hover:text-amber-600"
                          >
                            <Clock className="h-4 w-4" />
                          </button>
                          <button
                            onClick={() => startEdit(t)}
                            title="Điều phối / Đổi nhân sự"
                            className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-sky-500 hover:text-sky-600"
                          >
                            <Edit3 className="h-4 w-4" />
                          </button>
                          <button
                            onClick={() => handleDeleteTrip(t)}
                            title="Xóa chuyến"
                            className="rounded-lg border border-slate-200 p-1.5 text-slate-400 hover:border-rose-300 hover:text-rose-600"
                          >
                            <Trash2 className="h-4 w-4" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Pagination page={page} totalItems={trips.length} pageSize={10} onPageChange={setPage} />

      {/* Seat Map + Stop Times Modal */}
      <Modal
        open={seatModalTripId !== null}
        title={seatDetail ? `${seatDetail.trip.trip_code} • ${seatDetail.trip.route_name}` : 'Đang tải chi tiết chuyến...'}
        subtitle={seatDetail ? `${formatDateTime(seatDetail.trip.departure_time)} • Xe ${seatDetail.trip.plate_number} • TX: ${seatDetail.trip.driver_name || '—'} • PX: ${seatDetail.trip.assistant_name || '—'}` : undefined}
        maxWidth="max-w-4xl"
        onClose={() => setSeatModalTripId(null)}
      >
        {seatDetail && (
          <div className="space-y-5">
            <div className="flex gap-2 border-b border-slate-200 pb-3">
              <button
                onClick={() => setDetailTab('seats')}
                className={`rounded-xl px-4 py-2 text-xs font-bold transition ${
                  detailTab === 'seats' ? 'bg-[#C8102E] text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
                }`}
              >
                Sơ đồ ghế & Hành khách ({seatDetail.passengers.length})
              </button>
              <button
                onClick={() => setDetailTab('stops')}
                className={`inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-bold transition ${
                  detailTab === 'stops' ? 'bg-[#C8102E] text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
                }`}
              >
                <Clock className="h-3.5 w-3.5" />
                Thời gian điểm đón / trả ({stopTimeRows.length})
              </button>
            </div>

            {detailTab === 'seats' ? (
              <div className="grid gap-6 lg:grid-cols-2">
                <div>
                  <AppSeatMap seats={seatDetail.seats} mode="inspect" price={seatDetail.trip.price} />
                </div>
                <div>
                  <h4 className="mb-3 text-sm font-bold text-slate-900">Danh sách hành khách ({seatDetail.passengers.length} đơn)</h4>
                  {seatDetail.passengers.length === 0 ? (
                    <div className="rounded-xl border border-dashed border-slate-200 py-10 text-center text-xs text-slate-400">
                      Chưa có hành khách nào đặt chuyến này.
                    </div>
                  ) : (
                    <div className="space-y-2.5">
                      {seatDetail.passengers.map((p) => {
                        const cur = p.is_dropped_off ? 'DA_DEN' : p.is_picked_up ? 'DA_SOAT' : 'CHUA_SOAT';
                        return (
                          <div key={p.booking_id} className="rounded-xl border border-slate-200 bg-white p-3.5 text-xs">
                            <div className="flex items-start justify-between gap-2">
                              <div>
                                <div className="font-bold text-slate-900">
                                  {p.passenger_name} • <span className="text-[#C8102E]">{p.passenger_phone}</span>
                                </div>
                                <div className="mt-1 text-slate-500">
                                  Mã: <strong className="font-mono">{p.booking_code}</strong> • Ghế: <strong className="text-slate-800">{p.seat_codes.join(', ')}</strong>
                                </div>
                                <div className="mt-0.5 text-slate-500">
                                  Đón: {p.pickup_stop || '—'} → Trả: {p.dropoff_stop || '—'}
                                </div>
                              </div>
                              <select
                                value={cur}
                                onChange={(e) => handlePassengerStatus(p.booking_id, e.target.value)}
                                className="rounded-lg border border-slate-200 bg-slate-50 px-2 py-1 text-xs font-bold outline-none focus:border-[#C8102E]"
                              >
                                <option value="CHUA_SOAT">Đã đặt (Chưa soát)</option>
                                <option value="DA_SOAT">Đang đi (Đã soát)</option>
                                <option value="DA_DEN">Đã đi (Đã đến)</option>
                              </select>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              </div>
            ) : (
              <div className="space-y-4">
                <div className="rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3 text-xs text-amber-900">
                  Chỉnh trực tiếp <strong>giờ dự kiến (HH:mm)</strong> hoặc <strong>số phút lệch từ giờ xuất bến ({addMinutesToHHMM(seatDetail.trip.departure_time, 0)})</strong> cho từng điểm đón và điểm trả.
                </div>
                <div className="space-y-2.5">
                  {stopTimeRows.map((row, idx) => (
                    <div key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-3.5 text-xs">
                      <div className="min-w-0 flex-1">
                        <div className="font-bold text-slate-900">#{row.stop_order} • {row.stop_name}</div>
                        <div className="text-slate-500">{row.address}</div>
                        <div className="mt-1.5 flex gap-3">
                          <label className="flex items-center gap-1.5 font-semibold text-emerald-700">
                            <input
                              type="checkbox"
                              checked={row.pickup_allowed}
                              onChange={(e) => {
                                const next = [...stopTimeRows];
                                next[idx] = { ...row, pickup_allowed: e.target.checked };
                                setStopTimeRows(next);
                              }}
                            />
                            Điểm đón
                          </label>
                          <label className="flex items-center gap-1.5 font-semibold text-sky-700">
                            <input
                              type="checkbox"
                              checked={row.dropoff_allowed}
                              onChange={(e) => {
                                const next = [...stopTimeRows];
                                next[idx] = { ...row, dropoff_allowed: e.target.checked };
                                setStopTimeRows(next);
                              }}
                            />
                            Điểm trả
                          </label>
                        </div>
                      </div>

                      <div className="flex items-center gap-2.5">
                        <div>
                          <label className="mb-0.5 block text-[10px] font-bold uppercase text-slate-400">Giờ dự kiến</label>
                          <input
                            type="time"
                            value={row.hhmm}
                            onChange={(e) => {
                              const hhmm = e.target.value;
                              const offset = diffMinutesFromBase(seatDetail.trip.departure_time, hhmm);
                              const next = [...stopTimeRows];
                              next[idx] = { ...row, hhmm, estimated_offset_minutes: offset };
                              setStopTimeRows(next);
                            }}
                            className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-bold text-[#C8102E] outline-none focus:border-[#C8102E] focus:bg-white"
                          />
                        </div>
                        <div>
                          <label className="mb-0.5 block text-[10px] font-bold uppercase text-slate-400">+ Phút</label>
                          <input
                            type="number"
                            min={0}
                            value={row.estimated_offset_minutes}
                            onChange={(e) => {
                              const offset = Math.max(0, parseInt(e.target.value || '0', 10));
                              const hhmm = addMinutesToHHMM(seatDetail.trip.departure_time, offset);
                              const next = [...stopTimeRows];
                              next[idx] = { ...row, estimated_offset_minutes: offset, hhmm };
                              setStopTimeRows(next);
                            }}
                            className="w-20 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-bold text-slate-800 outline-none focus:border-[#C8102E] focus:bg-white"
                          />
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
                <div className="flex justify-end pt-2">
                  <button
                    type="button"
                    disabled={savingStops}
                    onClick={handleSaveTripStopTimes}
                    className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-5 py-2.5 text-xs font-bold text-white hover:bg-[#a60c25] disabled:opacity-60"
                  >
                    <Save className="h-4 w-4" />
                    {savingStops ? 'Đang lưu...' : 'Lưu thời gian điểm đón / trả'}
                  </button>
                </div>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Create Single Trip Modal (với Giờ đến dự kiến) */}
      <Modal
        open={createOpen}
        title="Phân công chuyến xe mới"
        subtitle="Bắt buộc chọn 1 Tài xế & 1 Phụ xe — cả 2 mặc định nhận chuyến ngay"
        onClose={() => setCreateOpen(false)}
      >
        <form onSubmit={handleCreateTrip} className="space-y-4 text-sm">
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Tuyến đường *</label>
              <select value={form.route_id} onChange={(e) => handleRouteOrDepChange(e.target.value, form.departure_time)} required className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {routes.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Xe phục vụ *</label>
              <select
                value={form.bus_id}
                onChange={(e) => {
                  const chosen = buses.find((b) => b.id === Number(e.target.value));
                  setForm({ ...form, bus_id: e.target.value, bus_class: chosen?.bus_class || form.bus_class });
                }}
                required
                className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2"
              >
                {buses.filter((b) => b.status === 'ACTIVE').map((b) => (
                  <option key={b.id} value={b.id}>{b.plate_number} ({b.bus_class} - {b.seat_capacity} chỗ)</option>
                ))}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Tài xế phụ trách (Bắt buộc) *</label>
              <select required value={form.driver_id} onChange={(e) => setForm({ ...form, driver_id: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {drivers.map((d) => <option key={d.id} value={d.id}>{d.name} ({d.phone})</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Phụ xe phụ trách (Bắt buộc) *</label>
              <select required value={form.assistant_id} onChange={(e) => setForm({ ...form, assistant_id: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {assistants.map((a) => <option key={a.id} value={a.id}>{a.name} ({a.phone})</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Giờ khởi hành *</label>
              <input type="datetime-local" value={form.departure_time} onChange={(e) => handleRouteOrDepChange(form.route_id, e.target.value)} required className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Giờ đến dự kiến *</label>
              <input type="datetime-local" value={form.arrival_time} onChange={(e) => setForm({ ...form, arrival_time: e.target.value })} required className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
            <div className="sm:col-span-2">
              <label className="mb-1 block text-xs font-bold text-slate-600">Giá vé (để trống = theo bảng giá tuyến)</label>
              <input type="number" value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} placeholder="VD: 150000" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
          </div>
          <div className="rounded-xl bg-sky-50 px-3.5 py-2.5 text-xs font-medium text-sky-800">
            ✓ Trạng thái mặc định: <strong>Đã phân công (DA_NHAN)</strong> — Tài xế và Phụ xe nhận chuyến trực tiếp và nhận thông báo ngay trên App.
          </div>
          <label className="flex items-center gap-2 text-xs text-slate-600">
            <input type="checkbox" checked={form.force} onChange={(e) => setForm({ ...form, force: e.target.checked })} className="rounded" />
            Bỏ qua cảnh báo trùng lịch xe/nhân sự (chỉ dùng khi test/demo)
          </label>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setCreateOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">Phân công & Tạo chuyến</button>
          </div>
        </form>
      </Modal>

      {/* Edit Trip Modal */}
      <Modal open={!!editTrip} title={`Điều phối chuyến ${editTrip?.trip_code || ''}`} subtitle={editTrip?.route_name} onClose={() => setEditTrip(null)}>
        <form onSubmit={handleSaveEdit} className="space-y-4 text-sm">
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Xe *</label>
              <select required value={editForm.bus_id} onChange={(e) => setEditForm({ ...editForm, bus_id: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {buses.map((b) => <option key={b.id} value={b.id}>{b.plate_number} ({b.bus_class})</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Trạng thái chuyến</label>
              <select value={editForm.status} onChange={(e) => setEditForm({ ...editForm, status: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="DA_NHAN">Đã phân công / Sắp chạy (DA_NHAN)</option>
                <option value="DANG_CHAY">Đang chạy (DANG_CHAY)</option>
                <option value="HOAN_THANH">Hoàn thành (HOAN_THANH)</option>
                <option value="HUY">Hủy chuyến (HUY)</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Tài xế (Bắt buộc) *</label>
              <select required value={editForm.driver_id} onChange={(e) => setEditForm({ ...editForm, driver_id: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {drivers.map((d) => <option key={d.id} value={d.id}>{d.name} ({d.phone})</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Phụ xe (Bắt buộc) *</label>
              <select required value={editForm.assistant_id} onChange={(e) => setEditForm({ ...editForm, assistant_id: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                {assistants.map((a) => <option key={a.id} value={a.id}>{a.name} ({a.phone})</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Giờ khởi hành</label>
              <input type="datetime-local" value={editForm.departure_time} onChange={(e) => setEditForm({ ...editForm, departure_time: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Giờ đến dự kiến</label>
              <input type="datetime-local" value={editForm.arrival_time} onChange={(e) => setEditForm({ ...editForm, arrival_time: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
            <div className="sm:col-span-2">
              <label className="mb-1 block text-xs font-bold text-slate-600">Giá vé (VNĐ)</label>
              <input type="number" value={editForm.price} onChange={(e) => setEditForm({ ...editForm, price: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
            </div>
          </div>
          {editForm.status === 'HUY' && (
            <div>
              <label className="mb-1 block text-xs font-bold text-rose-600">Lý do hủy chuyến (tự gửi thông báo tới khách đã đặt)</label>
              <input type="text" value={editForm.cancellation_reason} onChange={(e) => setEditForm({ ...editForm, cancellation_reason: e.target.value })} placeholder="VD: Sự cố kỹ thuật xe / Thời tiết xấu" className="w-full rounded-xl border border-rose-200 bg-rose-50/40 px-3 py-2" />
            </div>
          )}
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setEditTrip(null)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Đóng</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">Lưu thay đổi</button>
          </div>
        </form>
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
