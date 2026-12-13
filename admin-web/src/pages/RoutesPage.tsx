import React, { useEffect, useState } from 'react';
import { ChevronDown, ChevronRight, Clock, Edit3, MapPin, Plus, Save, Trash2 } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { addMinutesToHHMM, diffMinutesFromBase, formatCurrency } from '../lib/format';
import type { RouteItem, RouteStop } from '../types';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

export const RoutesPage: React.FC = () => {
  const [routes, setRoutes] = useState<RouteItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const [expandedId, setExpandedId] = useState<number | null>(1);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  // Route modal
  const [routeModalOpen, setRouteModalOpen] = useState(false);
  const [editingRoute, setEditingRoute] = useState<RouteItem | null>(null);
  const [rForm, setRForm] = useState({
    code: '', name: '', origin_province: '', destination_province: '',
    origin: '', destination: '', direction: 'OUTBOUND',
    bus_class_option: 'BOTH' as 'BOTH' | 'THUONG' | 'VIP',
    distance_km: '100', estimated_duration_minutes: '120',
    base_price_thuong: '120000', base_price_vip: '170000', is_active: true
  });

  // Stop modal
  const [stopModalRouteId, setStopModalRouteId] = useState<number | null>(null);
  const [editingStop, setEditingStop] = useState<RouteStop | null>(null);
  const [sForm, setSForm] = useState({
    stop_name: '', address: '', stop_order: '1', estimated_offset_minutes: '0',
    pickup_allowed: true, dropoff_allowed: true
  });

  // Batch edit stop times modal
  const [timesRoute, setTimesRoute] = useState<RouteItem | null>(null);
  const [sampleDepTime, setSampleDepTime] = useState('08:00');
  const [batchStops, setBatchStops] = useState<Array<{ id: number; stop_order: number; stop_name: string; address: string; estimated_offset_minutes: number; pickup_allowed: boolean; dropoff_allowed: boolean }>>([]);

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/routes');
      setRoutes(res.data.data || []);
    } catch (err) {
      showToast('error', getApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const openCreateRoute = () => {
    setEditingRoute(null);
    setRForm({
      code: '', name: '', origin_province: '', destination_province: '',
      origin: '', destination: '', direction: 'OUTBOUND',
      bus_class_option: 'BOTH',
      distance_km: '100', estimated_duration_minutes: '120',
      base_price_thuong: '120000', base_price_vip: '170000', is_active: true
    });
    setRouteModalOpen(true);
  };

  const openEditRoute = (r: RouteItem) => {
    setEditingRoute(r);
    const clsOpt: 'BOTH' | 'THUONG' | 'VIP' =
      r.base_price_thuong > 0 && r.base_price_vip > 0
        ? 'BOTH'
        : r.base_price_vip > 0
          ? 'VIP'
          : 'THUONG';
    setRForm({
      code: r.code, name: r.name, origin_province: r.origin_province,
      destination_province: r.destination_province, origin: r.origin,
      destination: r.destination, direction: r.direction,
      bus_class_option: clsOpt,
      distance_km: String(r.distance_km), estimated_duration_minutes: String(r.estimated_duration_minutes),
      base_price_thuong: String(r.base_price_thuong || 120000), base_price_vip: String(r.base_price_vip || 170000),
      is_active: r.is_active
    });
    setRouteModalOpen(true);
  };

  const saveRoute = async (e: React.FormEvent) => {
    e.preventDefault();
    const payload = {
      ...rForm,
      base_price_thuong: rForm.bus_class_option === 'VIP' ? 0 : Number(rForm.base_price_thuong || 0),
      base_price_vip: rForm.bus_class_option === 'THUONG' ? 0 : Number(rForm.base_price_vip || 0)
    };
    try {
      if (editingRoute) {
        await api.put(`/admin/routes/${editingRoute.id}`, payload);
        showToast('success', 'Đã cập nhật tuyến đường.');
      } else {
        await api.post('/admin/routes', payload);
        showToast('success', 'Đã thêm tuyến đường mới.');
      }
      setRouteModalOpen(false);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const deleteRoute = async (r: RouteItem) => {
    if (!window.confirm(`Bạn có chắc muốn XÓA tuyến "${r.name}" (${r.code})?\nTất cả điểm dừng và các chuyến chưa có đơn đặt vé thuộc tuyến này sẽ bị xóa.`)) return;
    try {
      const res = await api.delete(`/admin/routes/${r.id}`);
      showToast('success', res.data.message || `Đã xóa tuyến ${r.name}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const toggleActive = async (r: RouteItem) => {
    try {
      await api.put(`/admin/routes/${r.id}`, { is_active: !r.is_active });
      showToast('success', `${!r.is_active ? 'Đã bật' : 'Đã ẩn'} tuyến ${r.name}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const openAddStop = (route: RouteItem) => {
    setStopModalRouteId(route.id);
    setEditingStop(null);
    const nextOrder = (route.stops[route.stops.length - 1]?.stop_order || 0) + 1;
    setSForm({
      stop_name: '', address: '', stop_order: String(nextOrder),
      estimated_offset_minutes: String(route.estimated_duration_minutes),
      pickup_allowed: true, dropoff_allowed: true
    });
  };

  const openEditStop = (routeId: number, s: RouteStop) => {
    setStopModalRouteId(routeId);
    setEditingStop(s);
    setSForm({
      stop_name: s.stop_name, address: s.address, stop_order: String(s.stop_order),
      estimated_offset_minutes: String(s.estimated_offset_minutes),
      pickup_allowed: s.pickup_allowed, dropoff_allowed: s.dropoff_allowed
    });
  };

  const saveStop = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!stopModalRouteId) return;
    try {
      if (editingStop) {
        await api.put(`/admin/stops/${editingStop.id}`, sForm);
        showToast('success', 'Đã cập nhật điểm dừng.');
      } else {
        await api.post(`/admin/routes/${stopModalRouteId}/stops`, sForm);
        showToast('success', 'Đã thêm điểm dừng mới.');
      }
      setStopModalRouteId(null);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const deleteStop = async (stopId: number) => {
    if (!window.confirm('Xóa điểm dừng này khỏi tuyến?')) return;
    try {
      await api.delete(`/admin/stops/${stopId}`);
      showToast('success', 'Đã xóa điểm dừng.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const openBatchStopTimes = (r: RouteItem) => {
    setTimesRoute(r);
    setSampleDepTime('08:00');
    setBatchStops(
      r.stops.map((s) => ({
        id: s.id,
        stop_order: s.stop_order,
        stop_name: s.stop_name,
        address: s.address,
        estimated_offset_minutes: s.estimated_offset_minutes,
        pickup_allowed: s.pickup_allowed,
        dropoff_allowed: s.dropoff_allowed
      }))
    );
  };

  const saveBatchStopTimes = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!timesRoute) return;
    try {
      await api.put(`/admin/routes/${timesRoute.id}/stops-times`, {
        stops: batchStops.map((s) => ({
          id: s.id,
          estimated_offset_minutes: s.estimated_offset_minutes,
          pickup_allowed: s.pickup_allowed,
          dropoff_allowed: s.dropoff_allowed
        }))
      });
      setTimesRoute(null);
      showToast('success', 'Đã cập nhật thời gian từng điểm đón / trả và đồng bộ lịch chuyến.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Tuyến đường & Điểm đón / trả"
        subtitle={`Quản lý ${routes.length} tuyến liên tỉnh, bảng giá Thường/VIP và lộ trình các trạm dừng`}
        actions={
          <button onClick={openCreateRoute} className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">
            <Plus className="h-4 w-4" /> Thêm tuyến mới
          </button>
        }
      />

      {loading ? (
        <div className="py-12 text-center text-sm text-slate-400">Đang tải tuyến đường...</div>
      ) : (
        <div className="space-y-3">
          {paginate(routes, page, 10).map((r) => {
            const open = expandedId === r.id;
            return (
              <div key={r.id} className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
                <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-4">
                  <button onClick={() => setExpandedId(open ? null : r.id)} className="flex items-center gap-3 text-left">
                    {open ? <ChevronDown className="h-4 w-4 text-slate-400" /> : <ChevronRight className="h-4 w-4 text-slate-400" />}
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="rounded bg-slate-100 px-2 py-0.5 font-mono text-xs font-bold text-slate-700">{r.code}</span>
                        <span className="text-base font-bold text-slate-900">{r.name}</span>
                        <Badge className={r.base_price_thuong > 0 && r.base_price_vip > 0 ? 'border-sky-200 bg-sky-50 text-sky-700' : r.base_price_vip > 0 ? 'border-amber-200 bg-amber-50 text-amber-700' : 'border-slate-200 bg-slate-100 text-slate-700'}>
                          {r.base_price_thuong > 0 && r.base_price_vip > 0 ? 'Thường & VIP' : r.base_price_vip > 0 ? 'Chỉ VIP' : 'Chỉ Thường'}
                        </Badge>
                        <Badge className={r.is_active ? 'border-emerald-200 bg-emerald-50 text-emerald-700' : 'border-slate-200 bg-slate-100 text-slate-500'}>
                          {r.is_active ? 'Đang mở' : 'Tạm ẩn'}
                        </Badge>
                      </div>
                      <div className="mt-1 text-xs text-slate-500">
                        {r.origin} → {r.destination} • {r.distance_km} km • {r.estimated_duration_minutes} phút • {r.stops.length} điểm dừng • {r.trips_count || 0} chuyến
                      </div>
                    </div>
                  </button>

                  <div className="flex flex-wrap items-center gap-4">
                    <div className="text-right text-xs">
                      {r.base_price_thuong > 0 && <div className="text-slate-500">Thường: <strong className="text-slate-900">{formatCurrency(r.base_price_thuong)}</strong></div>}
                      {r.base_price_vip > 0 && <div className="text-slate-500">VIP: <strong className="text-[#C8102E]">{formatCurrency(r.base_price_vip)}</strong></div>}
                    </div>
                    <div className="flex items-center gap-1.5">
                      <button onClick={() => openEditRoute(r)} title="Sửa tuyến" className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-sky-400 hover:text-sky-600">
                        <Edit3 className="h-4 w-4" />
                      </button>
                      <button onClick={() => toggleActive(r)} className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-bold text-slate-600 hover:bg-slate-50">
                        {r.is_active ? 'Ẩn tuyến' : 'Mở lại'}
                      </button>
                      <button onClick={() => deleteRoute(r)} title="Xóa tuyến" className="rounded-lg border border-slate-200 p-1.5 text-slate-400 hover:border-rose-300 hover:bg-rose-50 hover:text-rose-600">
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </div>
                  </div>
                </div>

                {open && (
                  <div className="border-t border-slate-100 bg-slate-50/70 px-5 py-4">
                    <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                      <div className="text-xs font-bold uppercase text-slate-500">Danh sách điểm đón / trả dọc tuyến</div>
                      <div className="flex items-center gap-2">
                        <button onClick={() => openBatchStopTimes(r)} className="inline-flex items-center gap-1 rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-bold text-amber-800 hover:bg-amber-100">
                          <Clock className="h-3.5 w-3.5" /> Chỉnh thời gian đón / trả
                        </button>
                        <button onClick={() => openAddStop(r)} className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-bold text-white hover:bg-slate-800">
                          <Plus className="h-3.5 w-3.5" /> Thêm điểm dừng
                        </button>
                      </div>
                    </div>
                    <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
                      {r.stops.map((s) => (
                        <div key={s.id} className="flex items-start justify-between gap-2 rounded-xl border border-slate-200 bg-white p-3 text-xs">
                          <div className="min-w-0">
                            <div className="flex items-center gap-1.5 font-bold text-slate-900">
                              <MapPin className="h-3.5 w-3.5 shrink-0 text-[#C8102E]" />
                              <span>#{s.stop_order} • {s.stop_name}</span>
                            </div>
                            <div className="mt-0.5 text-slate-500">{s.address}</div>
                            <div className="mt-1.5 flex flex-wrap gap-1.5">
                              <span className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] font-semibold">+{s.estimated_offset_minutes} phút</span>
                              {s.pickup_allowed && <span className="rounded bg-emerald-50 px-1.5 py-0.5 text-[10px] font-bold text-emerald-700">Đón khách</span>}
                              {s.dropoff_allowed && <span className="rounded bg-sky-50 px-1.5 py-0.5 text-[10px] font-bold text-sky-700">Trả khách</span>}
                            </div>
                          </div>
                          <div className="flex shrink-0 gap-1">
                            <button onClick={() => openEditStop(r.id, s)} className="rounded p-1 text-slate-400 hover:bg-slate-100 hover:text-sky-600"><Edit3 className="h-3.5 w-3.5" /></button>
                            <button onClick={() => deleteStop(s.id)} className="rounded p-1 text-slate-400 hover:bg-rose-50 hover:text-rose-600"><Trash2 className="h-3.5 w-3.5" /></button>
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            );
          })}
          <Pagination page={page} totalItems={routes.length} pageSize={10} onPageChange={setPage} />
        </div>
      )}

      {/* Route Modal */}
      <Modal open={routeModalOpen} title={editingRoute ? `Sửa tuyến ${editingRoute.code}` : 'Thêm tuyến đường mới'} onClose={() => setRouteModalOpen(false)}>
        <form onSubmit={saveRoute} className="space-y-4 text-sm">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Mã tuyến *</label><input required value={rForm.code} onChange={(e) => setRForm({ ...rForm, code: e.target.value })} placeholder="VD: HN-NA" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Tên hiển thị *</label><input required value={rForm.name} onChange={(e) => setRForm({ ...rForm, name: e.target.value })} placeholder="Hà Nội → Nghệ An" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Tỉnh đi *</label><input required value={rForm.origin_province} onChange={(e) => setRForm({ ...rForm, origin_province: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Tỉnh đến *</label><input required value={rForm.destination_province} onChange={(e) => setRForm({ ...rForm, destination_province: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Bến xuất phát *</label><input required value={rForm.origin} onChange={(e) => setRForm({ ...rForm, origin: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Bến đến *</label><input required value={rForm.destination} onChange={(e) => setRForm({ ...rForm, destination: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Cự ly (km)</label><input type="number" value={rForm.distance_km} onChange={(e) => setRForm({ ...rForm, distance_km: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Thời gian (phút)</label><input type="number" value={rForm.estimated_duration_minutes} onChange={(e) => setRForm({ ...rForm, estimated_duration_minutes: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div className="sm:col-span-2">
              <label className="mb-1 block text-xs font-bold text-slate-600">Hạng xe phục vụ cho tuyến *</label>
              <select
                value={rForm.bus_class_option}
                onChange={(e) => setRForm({ ...rForm, bus_class_option: e.target.value as 'BOTH' | 'THUONG' | 'VIP' })}
                className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 font-semibold"
              >
                <option value="BOTH">Cả 2 hạng (Thường 40 chỗ & VIP 30 chỗ)</option>
                <option value="THUONG">Chỉ xe Thường (40 chỗ)</option>
                <option value="VIP">Chỉ xe VIP (30 chỗ)</option>
              </select>
            </div>
            {rForm.bus_class_option !== 'VIP' && (
              <div><label className="mb-1 block text-xs font-bold text-slate-600">Giá xe Thường (VNĐ) *</label><input type="number" required value={rForm.base_price_thuong} onChange={(e) => setRForm({ ...rForm, base_price_thuong: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            )}
            {rForm.bus_class_option !== 'THUONG' && (
              <div><label className="mb-1 block text-xs font-bold text-slate-600">Giá xe VIP (VNĐ) *</label><input type="number" required value={rForm.base_price_vip} onChange={(e) => setRForm({ ...rForm, base_price_vip: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            )}
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setRouteModalOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Lưu tuyến</button>
          </div>
        </form>
      </Modal>

      {/* Stop Modal */}
      <Modal open={stopModalRouteId !== null} title={editingStop ? 'Cập nhật điểm dừng' : 'Thêm điểm dừng mới'} onClose={() => setStopModalRouteId(null)}>
        <form onSubmit={saveStop} className="space-y-4 text-sm">
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Tên điểm đón / trả *</label><input required value={sForm.stop_name} onChange={(e) => setSForm({ ...sForm, stop_name: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Địa chỉ chi tiết *</label><input required value={sForm.address} onChange={(e) => setSForm({ ...sForm, address: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Thứ tự dừng</label><input type="number" required value={sForm.stop_order} onChange={(e) => setSForm({ ...sForm, stop_order: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Lệch giờ xuất bến (phút)</label><input type="number" value={sForm.estimated_offset_minutes} onChange={(e) => setSForm({ ...sForm, estimated_offset_minutes: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          </div>
          <div className="flex gap-6 text-xs font-semibold text-slate-700">
            <label className="flex items-center gap-2"><input type="checkbox" checked={sForm.pickup_allowed} onChange={(e) => setSForm({ ...sForm, pickup_allowed: e.target.checked })} /> Cho phép đón khách</label>
            <label className="flex items-center gap-2"><input type="checkbox" checked={sForm.dropoff_allowed} onChange={(e) => setSForm({ ...sForm, dropoff_allowed: e.target.checked })} /> Cho phép trả khách</label>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setStopModalRouteId(null)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Lưu điểm dừng</button>
          </div>
        </form>
      </Modal>

      {/* Batch Stop Times Modal */}
      <Modal
        open={!!timesRoute}
        title={`Chỉnh thời gian điểm đón / trả • ${timesRoute?.name || ''}`}
        subtitle="Chỉnh trực tiếp giờ (HH:mm) theo ca mẫu hoặc số phút lệch từ giờ xuất bến"
        maxWidth="max-w-3xl"
        onClose={() => setTimesRoute(null)}
      >
        {timesRoute && (
          <form onSubmit={saveBatchStopTimes} className="space-y-4 text-sm">
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-slate-50 px-4 py-3 text-xs">
              <span className="font-semibold text-slate-600">Giờ xuất bến mốc để tính hiển thị:</span>
              <div className="flex items-center gap-2">
                {['08:00', '14:00'].map((slot) => (
                  <button
                    key={slot}
                    type="button"
                    onClick={() => setSampleDepTime(slot)}
                    className={`rounded-lg px-2.5 py-1 font-bold ${sampleDepTime === slot ? 'bg-[#C8102E] text-white' : 'bg-white border border-slate-200 text-slate-600'}`}
                  >
                    Ca {slot}
                  </button>
                ))}
                <input
                  type="time"
                  value={sampleDepTime}
                  onChange={(e) => setSampleDepTime(e.target.value)}
                  className="rounded-lg border border-slate-200 bg-white px-2 py-1 font-bold text-slate-800"
                />
              </div>
            </div>

            <div className="space-y-2.5">
              {batchStops.map((s, idx) => {
                const baseIso = `2026-12-09T${sampleDepTime}:00`;
                const clockVal = addMinutesToHHMM(baseIso, s.estimated_offset_minutes);
                return (
                  <div key={s.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-3 text-xs">
                    <div className="min-w-0 flex-1">
                      <div className="font-bold text-slate-900">#{s.stop_order} • {s.stop_name}</div>
                      <div className="text-slate-500">{s.address}</div>
                      <div className="mt-1 flex gap-3">
                        <label className="flex items-center gap-1 font-semibold text-emerald-700">
                          <input
                            type="checkbox"
                            checked={s.pickup_allowed}
                            onChange={(e) => {
                              const next = [...batchStops];
                              next[idx] = { ...s, pickup_allowed: e.target.checked };
                              setBatchStops(next);
                            }}
                          />
                          Đón
                        </label>
                        <label className="flex items-center gap-1 font-semibold text-sky-700">
                          <input
                            type="checkbox"
                            checked={s.dropoff_allowed}
                            onChange={(e) => {
                              const next = [...batchStops];
                              next[idx] = { ...s, dropoff_allowed: e.target.checked };
                              setBatchStops(next);
                            }}
                          />
                          Trả
                        </label>
                      </div>
                    </div>

                    <div className="flex items-center gap-2.5">
                      <div>
                        <label className="mb-0.5 block text-[10px] font-bold uppercase text-slate-400">Giờ ca {sampleDepTime}</label>
                        <input
                          type="time"
                          value={clockVal}
                          onChange={(e) => {
                            const offset = diffMinutesFromBase(baseIso, e.target.value);
                            const next = [...batchStops];
                            next[idx] = { ...s, estimated_offset_minutes: offset };
                            setBatchStops(next);
                          }}
                          className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 font-bold text-[#C8102E]"
                        />
                      </div>
                      <div>
                        <label className="mb-0.5 block text-[10px] font-bold uppercase text-slate-400">+ Phút</label>
                        <input
                          type="number"
                          min={0}
                          value={s.estimated_offset_minutes}
                          onChange={(e) => {
                            const offset = Math.max(0, parseInt(e.target.value || '0', 10));
                            const next = [...batchStops];
                            next[idx] = { ...s, estimated_offset_minutes: offset };
                            setBatchStops(next);
                          }}
                          className="w-20 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 font-bold text-slate-800"
                        />
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setTimesRoute(null)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
              <button type="submit" className="inline-flex items-center gap-1.5 rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">
                <Save className="h-4 w-4" /> Lưu toàn bộ thời gian
              </button>
            </div>
          </form>
        )}
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
