import React, { useEffect, useState } from 'react';
import { Bus as BusIcon, Edit3, Plus, Trash2 } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import type { Bus } from '../types';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

const BUS_STATUS: Record<string, { label: string; cls: string }> = {
  ACTIVE: { label: 'Hoạt động', cls: 'border-emerald-200 bg-emerald-50 text-emerald-700' },
  MAINTENANCE: { label: 'Bảo trì', cls: 'border-amber-200 bg-amber-50 text-amber-700' },
  INACTIVE: { label: 'Ngưng chạy', cls: 'border-slate-200 bg-slate-100 text-slate-600' }
};

export const BusesPage: React.FC = () => {
  const [buses, setBuses] = useState<Bus[]>([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<Bus | null>(null);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);
  const [form, setForm] = useState({
    plate_number: '', bus_class: 'THUONG', seat_capacity: '40', seat_floors: '2', model_name: '', status: 'ACTIVE'
  });

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/buses');
      setBuses(res.data.data || []);
    } catch (err) {
      showToast('error', getApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const openCreate = () => {
    setEditing(null);
    setForm({ plate_number: '', bus_class: 'THUONG', seat_capacity: '40', seat_floors: '2', model_name: '', status: 'ACTIVE' });
    setModalOpen(true);
  };

  const openEdit = (b: Bus) => {
    setEditing(b);
    setForm({
      plate_number: b.plate_number, bus_class: b.bus_class, seat_capacity: String(b.seat_capacity),
      seat_floors: String(b.seat_floors), model_name: b.model_name, status: b.status
    });
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      if (editing) {
        await api.put(`/admin/buses/${editing.id}`, form);
        showToast('success', 'Đã cập nhật thông tin xe.');
      } else {
        await api.post('/admin/buses', form);
        showToast('success', 'Đã thêm xe mới vào đội xe.');
      }
      setModalOpen(false);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const handleDelete = async (b: Bus) => {
    if (!window.confirm(`Xóa xe ${b.plate_number}?`)) return;
    try {
      await api.delete(`/admin/buses/${b.id}`);
      showToast('success', `Đã xóa xe ${b.plate_number}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Quản lý Đội xe"
        subtitle="Danh sách xe Thường (40 chỗ) và VIP (30 giường nằm), quản lý tình trạng hoạt động và bảo trì"
        actions={
          <button onClick={openCreate} className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">
            <Plus className="h-4 w-4" /> Thêm xe mới
          </button>
        }
      />

      {loading ? (
        <div className="py-12 text-center text-sm text-slate-400">Đang tải danh sách xe...</div>
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
            {paginate(buses, page, 10).map((b) => {
            const st = BUS_STATUS[b.status] || BUS_STATUS.ACTIVE;
            return (
              <div key={b.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs transition hover:border-rose-200">
                <div className="flex items-start justify-between">
                  <div className="flex items-center gap-3">
                    <div className={`flex h-11 w-11 items-center justify-center rounded-xl ${b.bus_class === 'VIP' ? 'bg-amber-50 text-amber-600' : 'bg-rose-50 text-[#C8102E]'}`}>
                      <BusIcon className="h-5 w-5" />
                    </div>
                    <div>
                      <div className="text-lg font-extrabold tracking-tight text-slate-900">{b.plate_number}</div>
                      <div className="text-xs font-semibold text-slate-500">{b.bus_class === 'VIP' ? 'Hạng VIP' : 'Hạng Thường'} • {b.seat_capacity} chỗ • {b.seat_floors} tầng</div>
                    </div>
                  </div>
                  <Badge className={st.cls}>{st.label}</Badge>
                </div>

                <div className="mt-4 rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs text-slate-600">
                  <div className="font-semibold text-slate-800">{b.model_name}</div>
                  <div className="mt-0.5 text-slate-500">Tổng số chuyến đã phân công: <strong>{b.trips_count || 0}</strong></div>
                </div>

                <div className="mt-4 flex justify-end gap-2">
                  <button onClick={() => openEdit(b)} className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-bold text-slate-700 hover:border-sky-400 hover:text-sky-600">
                    <Edit3 className="h-3.5 w-3.5" /> Sửa
                  </button>
                  <button onClick={() => handleDelete(b)} className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-bold text-slate-500 hover:border-rose-300 hover:text-rose-600">
                    <Trash2 className="h-3.5 w-3.5" /> Xóa
                  </button>
                </div>
              </div>
            );
          })}
          </div>
          <Pagination page={page} totalItems={buses.length} pageSize={10} onPageChange={setPage} />
        </>
      )}

      <Modal open={modalOpen} title={editing ? `Cập nhật xe ${editing.plate_number}` : 'Thêm xe mới'} onClose={() => setModalOpen(false)}>
        <form onSubmit={handleSave} className="space-y-4 text-sm">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Biển số xe *</label><input required value={form.plate_number} onChange={(e) => setForm({ ...form, plate_number: e.target.value })} placeholder="29B-999.88" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Hạng xe</label>
              <select
                value={form.bus_class}
                onChange={(e) => setForm({ ...form, bus_class: e.target.value, seat_capacity: e.target.value === 'VIP' ? '30' : '40' })}
                className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2"
              >
                <option value="THUONG">Thường (40 chỗ)</option>
                <option value="VIP">VIP (30 chỗ)</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Số chỗ</label>
              <select value={form.seat_capacity} onChange={(e) => setForm({ ...form, seat_capacity: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="40">40 chỗ</option>
                <option value="30">30 chỗ</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Trạng thái</label>
              <select value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="ACTIVE">Đang hoạt động (ACTIVE)</option>
                <option value="MAINTENANCE">Đang bảo trì (MAINTENANCE)</option>
                <option value="INACTIVE">Ngưng hoạt động (INACTIVE)</option>
              </select>
            </div>
          </div>
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Dòng xe / Mô tả *</label><input required value={form.model_name} onChange={(e) => setForm({ ...form, model_name: e.target.value })} placeholder="Thaco Mobihome 30 Giường nằm VIP" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Lưu thông tin xe</button>
          </div>
        </form>
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
