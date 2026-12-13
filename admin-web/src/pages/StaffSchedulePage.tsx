import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { AlertTriangle, Calendar, Clock, Eye, Plus, RefreshCw } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { addMinutesToHHMM, formatDateOnly, ROLE_META, TRIP_STATUS_META } from '../lib/format';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

interface StaffTripRow {
  id: number;
  trip_code: string;
  route_name: string;
  bus_class: string;
  plate_number: string;
  departure_time: string;
  arrival_time: string;
  status: string;
  assigned_as: 'TAI_XE' | 'PHU_XE';
  partner_name: string;
  has_overlap: boolean;
}

interface StaffScheduleItem {
  id: number;
  name: string;
  phone: string;
  email: string;
  role: 'TAI_XE' | 'PHU_XE';
  driver_license?: string | null;
  trips_count: number;
  running_count: number;
  overlap_count: number;
  trips: StaffTripRow[];
}

export const StaffSchedulePage: React.FC = () => {
  const navigate = useNavigate();
  const [staffList, setStaffList] = useState<StaffScheduleItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [dateFilter, setDateFilter] = useState('');
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [selectedStaffId, setSelectedStaffId] = useState<string>('ALL');
  const [staffPage, setStaffPage] = useState(1);

  // Detail modal state
  const [detailStaff, setDetailStaff] = useState<StaffScheduleItem | null>(null);
  const [detailTripPage, setDetailTripPage] = useState(1);

  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/staff-schedule', {
        params: {
          date: dateFilter || undefined,
          role: roleFilter,
          staff_id: selectedStaffId !== 'ALL' ? selectedStaffId : undefined
        }
      });
      const list: StaffScheduleItem[] = res.data.data || [];
      setStaffList(list);
      setStaffPage(1);
      if (detailStaff) {
        const refreshed = list.find((s) => s.id === detailStaff.id) || null;
        setDetailStaff(refreshed);
      }
    } catch (err) {
      showToast('error', getApiError(err, 'Không tải được lịch phân công nhân sự.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, [dateFilter, roleFilter, selectedStaffId]);

  const openDetail = (staff: StaffScheduleItem) => {
    setDetailStaff(staff);
    setDetailTripPage(1);
  };

  const visibleStaff = paginate(staffList, staffPage, 10);
  const visibleDetailTrips = detailStaff ? paginate(detailStaff.trips, detailTripPage, 10) : [];

  return (
    <div>
      <PageHeader
        title="Lịch phân công Tài xế & Phụ xe"
        actions={
          <button
            onClick={load}
            className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-bold text-slate-700 hover:bg-slate-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            Làm mới
          </button>
        }
      />

      {/* Filter Bar */}
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
        <div className="flex flex-wrap items-center gap-2">
          {[
            { id: 'ALL', label: 'Tất cả nhân sự' },
            { id: 'TAI_XE', label: 'Tài xế' },
            { id: 'PHU_XE', label: 'Phụ xe' }
          ].map((tab) => (
            <button
              key={tab.id}
              onClick={() => { setRoleFilter(tab.id); setSelectedStaffId('ALL'); }}
              className={`rounded-xl px-3.5 py-1.5 text-xs font-bold transition ${
                roleFilter === tab.id ? 'bg-[#C8102E] text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            onClick={() => setDateFilter('')}
            className={`rounded-xl px-3 py-1.5 text-xs font-bold transition ${
              dateFilter === '' ? 'bg-slate-900 text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
            }`}
          >
            Tất cả ngày
          </button>
          <div className="relative flex items-center">
            <Calendar className="pointer-events-none absolute left-2.5 h-3.5 w-3.5 text-slate-400" />
            <input
              type="date"
              value={dateFilter}
              onChange={(e) => setDateFilter(e.target.value)}
              className="rounded-xl border border-slate-200 bg-slate-50 py-1.5 pl-8 pr-3 text-xs font-semibold outline-none focus:border-[#C8102E] focus:bg-white"
            />
          </div>
          {staffList.length > 0 && (
            <select
              value={selectedStaffId}
              onChange={(e) => setSelectedStaffId(e.target.value)}
              className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold outline-none focus:border-[#C8102E]"
            >
              <option value="ALL">Mọi nhân sự ({staffList.length})</option>
              {staffList.map((s) => (
                <option key={s.id} value={s.id}>{s.name} ({s.role === 'TAI_XE' ? 'Tài xế' : 'Phụ xe'})</option>
              ))}
            </select>
          )}
        </div>
      </div>

      {/* Staff Summary List (10 per page) */}
      {loading ? (
        <div className="py-12 text-center text-sm text-slate-400">Đang tải lịch phân công nhân sự...</div>
      ) : staffList.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-200 bg-white py-12 text-center text-sm text-slate-400">
          Chưa có Tài xế hoặc Phụ xe đang hoạt động.
        </div>
      ) : (
        <>
          <div className="space-y-3">
            {visibleStaff.map((staff) => {
              const rm = ROLE_META[staff.role];
              const assignParam = staff.role === 'TAI_XE' ? `assign_driver=${staff.id}` : `assign_assistant=${staff.id}`;

              return (
                <div
                  key={staff.id}
                  className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white px-5 py-4 shadow-xs transition hover:border-rose-200"
                >
                  <div className="flex items-center gap-3.5">
                    <div className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-sm font-extrabold ${staff.role === 'TAI_XE' ? 'bg-sky-100 text-sky-700' : 'bg-violet-100 text-violet-700'}`}>
                      {staff.name.split(' ').slice(-1)[0]?.charAt(0) || 'N'}
                    </div>
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-base font-extrabold text-slate-900">{staff.name}</span>
                        <Badge className={rm.cls}>{rm.label}</Badge>
                        {staff.trips_count === 0 ? (
                          <Badge className="border-emerald-200 bg-emerald-50 text-emerald-700">Đang rảnh</Badge>
                        ) : (
                          <Badge className="border-slate-200 bg-slate-100 text-slate-700">{staff.trips_count} ca phân công</Badge>
                        )}
                        {staff.running_count > 0 && (
                          <Badge className="border-emerald-300 bg-emerald-100 text-emerald-800">
                            Đang chạy {staff.running_count}
                          </Badge>
                        )}
                        {staff.overlap_count > 0 && (
                          <Badge className="border-rose-200 bg-rose-50 text-rose-700">
                            <AlertTriangle className="h-3 w-3" /> {staff.overlap_count} ca trùng giờ
                          </Badge>
                        )}
                      </div>
                      <div className="mt-0.5 text-xs text-slate-500">
                        SĐT: <strong>{staff.phone}</strong>
                        {staff.driver_license ? <> • Bằng lái: <strong>{staff.driver_license}</strong></> : null}
                      </div>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      onClick={() => openDetail(staff)}
                      className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-bold text-slate-700 transition hover:border-[#C8102E] hover:text-[#C8102E]"
                    >
                      <Eye className="h-3.5 w-3.5" />
                      Xem chi tiết
                    </button>
                    <button
                      onClick={() => navigate(`/trips?${assignParam}${dateFilter ? `&date=${dateFilter}` : ''}`)}
                      className="inline-flex items-center gap-1.5 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white shadow-xs transition hover:bg-[#a60c25]"
                    >
                      <Plus className="h-3.5 w-3.5" />
                      Phân công chuyến mới
                    </button>
                  </div>
                </div>
              );
            })}
          </div>

          <Pagination page={staffPage} totalItems={staffList.length} pageSize={10} onPageChange={setStaffPage} />
        </>
      )}

      {/* Staff Schedule Detail Modal (không có cột Ghế đặt) */}
      <Modal
        open={!!detailStaff}
        title={detailStaff ? `Chi tiết lịch phân công • ${detailStaff.name}` : ''}
        subtitle={
          detailStaff
            ? `${detailStaff.role === 'TAI_XE' ? 'Tài xế' : 'Phụ xe'} • SĐT: ${detailStaff.phone}${dateFilter ? ` • Ngày ${formatDateOnly(dateFilter)}` : ''} • ${detailStaff.trips_count} ca chuyến xe`
            : undefined
        }
        maxWidth="max-w-4xl"
        onClose={() => setDetailStaff(null)}
      >
        {detailStaff && (
          <div>
            {detailStaff.trips.length === 0 ? (
              <div className="rounded-xl border border-dashed border-emerald-200 bg-emerald-50/40 py-10 text-center text-sm font-semibold text-emerald-700">
                Nhân sự hiện chưa có ca chuyến xe nào {dateFilter ? `trong ngày ${formatDateOnly(dateFilter)}` : ''}.
              </div>
            ) : (
              <>
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="border-b border-slate-200 bg-slate-50 text-[11px] font-bold uppercase text-slate-500">
                      <tr>
                        <th className="px-3 py-3">Ngày & Khung giờ</th>
                        <th className="px-3 py-3">Mã chuyến & Tuyến</th>
                        <th className="px-3 py-3">Xe</th>
                        <th className="px-3 py-3">{detailStaff.role === 'TAI_XE' ? 'Phụ xe đi cùng' : 'Tài xế đi cùng'}</th>
                        <th className="px-3 py-3">Trạng thái</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {visibleDetailTrips.map((t) => {
                        const st = TRIP_STATUS_META[t.status] || TRIP_STATUS_META.DA_NHAN;
                        const depHM = addMinutesToHHMM(t.departure_time, 0);
                        const arrHM = addMinutesToHHMM(t.arrival_time, 0);
                        return (
                          <tr key={`${detailStaff.id}-${t.id}`} className={t.has_overlap ? 'bg-rose-50/40' : 'hover:bg-slate-50/70'}>
                            <td className="px-3 py-3">
                              <div className="font-bold text-slate-900">{formatDateOnly(t.departure_time)}</div>
                              <div className="mt-0.5 inline-flex items-center gap-1 font-mono font-bold text-[#C8102E]">
                                <Clock className="h-3 w-3" /> {depHM} → {arrHM}
                              </div>
                              {t.has_overlap && (
                                <div className="mt-0.5 text-[10px] font-bold text-rose-600">⚠ Trùng giờ ca khác</div>
                              )}
                            </td>
                            <td className="px-3 py-3">
                              <div className="font-bold text-slate-900">{t.route_name}</div>
                              <div className="font-mono text-[11px] text-slate-500">{t.trip_code}</div>
                            </td>
                            <td className="px-3 py-3 font-semibold text-slate-700">
                              {t.plate_number}
                              <div className="text-[11px] font-normal text-slate-500">{t.bus_class === 'VIP' ? 'VIP 30 chỗ' : 'Thường 40 chỗ'}</div>
                            </td>
                            <td className="px-3 py-3 font-medium text-slate-700">{t.partner_name}</td>
                            <td className="px-3 py-3"><Badge className={st.cls}>{st.label}</Badge></td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>

                <Pagination
                  page={detailTripPage}
                  totalItems={detailStaff.trips.length}
                  pageSize={10}
                  onPageChange={setDetailTripPage}
                />
              </>
            )}
          </div>
        )}
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
