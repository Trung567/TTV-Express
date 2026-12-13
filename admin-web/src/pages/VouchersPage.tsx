import React, { useEffect, useState } from 'react';
import { Calendar, Edit3, Plus, Trash2 } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { formatCurrency, formatDateOnly, toDateInput } from '../lib/format';
import type { PeakHoliday, VoucherItem } from '../types';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

export const VouchersPage: React.FC = () => {
  const [vouchers, setVouchers] = useState<VoucherItem[]>([]);
  const [holidays, setHolidays] = useState<PeakHoliday[]>([]);
  const [loading, setLoading] = useState(true);
  const [vPage, setVPage] = useState(1);
  const [hPage, setHPage] = useState(1);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [vOpen, setVOpen] = useState(false);
  const [editingV, setEditingV] = useState<VoucherItem | null>(null);
  const [vForm, setVForm] = useState({
    code: '', title: '', description: '', category: 'ORDER_CONDITION', required_tier: 'VANG',
    discount_type: 'FIXED_AMOUNT', discount_value: '20000', max_discount: '',
    min_order_amount: '100000', min_seat_count: '1', valid_from: '2026-12-01', valid_to: '2027-03-31',
    exclude_peak_holidays: false, max_usage: '500', is_active: true
  });

  const [hOpen, setHOpen] = useState(false);
  const [hForm, setHForm] = useState({ name: '', start_date: '2027-01-01', end_date: '2027-01-03', note: '' });

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    setLoading(true);
    try {
      const [vRes, hRes] = await Promise.all([api.get('/admin/vouchers'), api.get('/admin/peak-holidays')]);
      setVouchers(vRes.data.data || []);
      setHolidays(hRes.data.data || []);
    } catch (err) {
      showToast('error', getApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const openCreateV = () => {
    setEditingV(null);
    setVForm({
      code: '', title: '', description: '', category: 'ORDER_CONDITION', required_tier: 'VANG',
      discount_type: 'FIXED_AMOUNT', discount_value: '20000', max_discount: '',
      min_order_amount: '100000', min_seat_count: '1', valid_from: '2026-12-01', valid_to: '2027-03-31',
      exclude_peak_holidays: false, max_usage: '500', is_active: true
    });
    setVOpen(true);
  };

  const openEditV = (v: VoucherItem) => {
    setEditingV(v);
    setVForm({
      code: v.code, title: v.title, description: v.description, category: v.category,
      required_tier: v.required_tier || 'VANG', discount_type: v.discount_type,
      discount_value: String(v.discount_value), max_discount: v.max_discount ? String(v.max_discount) : '',
      min_order_amount: String(v.min_order_amount), min_seat_count: String(v.min_seat_count),
      valid_from: toDateInput(v.valid_from), valid_to: toDateInput(v.valid_to),
      exclude_peak_holidays: v.exclude_peak_holidays, max_usage: String(v.max_usage), is_active: v.is_active
    });
    setVOpen(true);
  };

  const saveVoucher = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      if (editingV) {
        await api.put(`/admin/vouchers/${editingV.id}`, vForm);
        showToast('success', 'Đã cập nhật voucher.');
      } else {
        await api.post('/admin/vouchers', vForm);
        showToast('success', 'Đã tạo voucher mới.');
      }
      setVOpen(false);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const toggleVoucher = async (v: VoucherItem) => {
    try {
      await api.put(`/admin/vouchers/${v.id}`, { is_active: !v.is_active });
      showToast('success', `${!v.is_active ? 'Đã bật' : 'Đã tắt'} mã ${v.code}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const deleteVoucher = async (v: VoucherItem) => {
    if (!window.confirm(`Xóa mã ${v.code}?`)) return;
    try {
      await api.delete(`/admin/vouchers/${v.id}`);
      showToast('success', `Đã xóa mã ${v.code}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const saveHoliday = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/admin/peak-holidays', hForm);
      setHOpen(false);
      setHForm({ name: '', start_date: '2027-01-01', end_date: '2027-01-03', note: '' });
      showToast('success', 'Đã thêm ngày lễ cao điểm.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const deleteHoliday = async (id: number) => {
    if (!window.confirm('Xóa dịp lễ cao điểm này?')) return;
    try {
      await api.delete(`/admin/peak-holidays/${id}`);
      showToast('success', 'Đã xóa ngày lễ.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Voucher & Ngày lễ cao điểm"
        subtitle="Quản lý 3 nhóm mã giảm giá (Hạng thành viên, Khách mới, Điều kiện đơn) và lịch loại trừ dịp lễ"
        actions={
          <>
            <button onClick={() => setHOpen(true)} className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-bold text-slate-700 hover:bg-slate-50">
              <Calendar className="h-4 w-4" /> Thêm ngày lễ
            </button>
            <button onClick={openCreateV} className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">
              <Plus className="h-4 w-4" /> Tạo voucher
            </button>
          </>
        }
      />

      <div className="mb-6 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs font-bold uppercase text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Mã & Tiêu đề</th>
                <th className="px-4 py-3.5">Nhóm áp dụng</th>
                <th className="px-4 py-3.5">Mức giảm & Điều kiện</th>
                <th className="px-4 py-3.5">Hạn & Lượt dùng</th>
                <th className="px-4 py-3.5">Trạng thái</th>
                <th className="px-4 py-3.5 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr><td colSpan={6} className="px-4 py-10 text-center text-slate-400">Đang tải voucher...</td></tr>
              ) : (
                paginate(vouchers, vPage, 10).map((v) => (
                  <tr key={v.id} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3.5">
                      <div className="font-mono text-xs font-extrabold text-[#C8102E]">{v.code}</div>
                      <div className="font-bold text-slate-900">{v.title}</div>
                      <div className="max-w-xs truncate text-xs text-slate-500">{v.description}</div>
                    </td>
                    <td className="px-4 py-3.5 text-xs">
                      <Badge className={v.category === 'MEMBERSHIP' ? 'border-amber-200 bg-amber-50 text-amber-700' : v.category === 'NEW_CUSTOMER' ? 'border-emerald-200 bg-emerald-50 text-emerald-700' : 'border-sky-200 bg-sky-50 text-sky-700'}>
                        {v.category}
                      </Badge>
                      {v.required_tier && <div className="mt-1 font-semibold text-slate-600">Hạng: {v.required_tier}</div>}
                    </td>
                    <td className="px-4 py-3.5 text-xs text-slate-600">
                      <div className="font-bold text-slate-900">
                        {v.discount_type === 'PERCENTAGE' ? `Giảm ${v.discount_value}%${v.max_discount ? ` (tối đa ${formatCurrency(v.max_discount)})` : ''}` : `Giảm ${formatCurrency(v.discount_value)}`}
                      </div>
                      <div>Đơn ≥ {formatCurrency(v.min_order_amount)} • ≥ {v.min_seat_count} ghế</div>
                      {v.exclude_peak_holidays && <div className="text-rose-600">Trừ ngày lễ cao điểm</div>}
                    </td>
                    <td className="px-4 py-3.5 text-xs text-slate-600">
                      <div>{formatDateOnly(v.valid_from)} → {formatDateOnly(v.valid_to)}</div>
                      <div className="mt-0.5 font-semibold">Đã dùng: {v.used_count} / {v.max_usage}</div>
                    </td>
                    <td className="px-4 py-3.5">
                      <button onClick={() => toggleVoucher(v)}>
                        <Badge className={v.is_active ? 'border-emerald-200 bg-emerald-50 text-emerald-700' : 'border-slate-200 bg-slate-100 text-slate-500'}>
                          {v.is_active ? 'Đang bật' : 'Đã tắt'}
                        </Badge>
                      </button>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="inline-flex gap-1.5">
                        <button onClick={() => openEditV(v)} className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-sky-400 hover:text-sky-600"><Edit3 className="h-4 w-4" /></button>
                        <button onClick={() => deleteVoucher(v)} className="rounded-lg border border-slate-200 p-1.5 text-slate-400 hover:border-rose-300 hover:text-rose-600"><Trash2 className="h-4 w-4" /></button>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="mb-6">
        <Pagination page={vPage} totalItems={vouchers.length} pageSize={10} onPageChange={setVPage} />
      </div>

      {/* Peak Holidays Section */}
      <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
        <h2 className="mb-4 text-base font-bold text-slate-900">Lịch ngày lễ cao điểm ({holidays.length})</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {paginate(holidays, hPage, 10).map((h) => (
            <div key={h.id} className="flex items-start justify-between rounded-xl border border-amber-200/70 bg-amber-50/40 p-4 text-xs">
              <div>
                <div className="text-sm font-bold text-slate-900">{h.name}</div>
                <div className="mt-1 font-semibold text-amber-800">{formatDateOnly(h.start_date)} → {formatDateOnly(h.end_date)}</div>
                {h.note && <div className="mt-1 text-slate-500">{h.note}</div>}
              </div>
              <button onClick={() => deleteHoliday(h.id)} className="rounded p-1 text-slate-400 hover:bg-rose-50 hover:text-rose-600"><Trash2 className="h-4 w-4" /></button>
            </div>
          ))}
        </div>
        <Pagination page={hPage} totalItems={holidays.length} pageSize={10} onPageChange={setHPage} />
      </div>

      {/* Voucher Modal */}
      <Modal open={vOpen} title={editingV ? `Sửa voucher ${editingV.code}` : 'Tạo voucher mới'} onClose={() => setVOpen(false)}>
        <form onSubmit={saveVoucher} className="space-y-4 text-sm">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Mã code *</label><input required disabled={!!editingV} value={vForm.code} onChange={(e) => setVForm({ ...vForm, code: e.target.value })} placeholder="SALE30K" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 uppercase disabled:opacity-60" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Tiêu đề *</label><input required value={vForm.title} onChange={(e) => setVForm({ ...vForm, title: e.target.value })} placeholder="Giảm 30.000đ" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Nhóm</label>
              <select value={vForm.category} onChange={(e) => setVForm({ ...vForm, category: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="ORDER_CONDITION">Điều kiện đơn (ORDER_CONDITION)</option>
                <option value="MEMBERSHIP">Hạng thành viên (MEMBERSHIP)</option>
                <option value="NEW_CUSTOMER">Khách hàng mới (NEW_CUSTOMER)</option>
              </select>
            </div>
            {vForm.category === 'MEMBERSHIP' && (
              <div>
                <label className="mb-1 block text-xs font-bold text-slate-600">Hạng yêu cầu</label>
                <select value={vForm.required_tier} onChange={(e) => setVForm({ ...vForm, required_tier: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                  <option value="BAC">Bạc</option>
                  <option value="VANG">Vàng</option>
                  <option value="KIM_CUONG">Kim Cương</option>
                </select>
              </div>
            )}
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Loại giảm</label>
              <select value={vForm.discount_type} onChange={(e) => setVForm({ ...vForm, discount_type: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="FIXED_AMOUNT">Số tiền cố định (VNĐ)</option>
                <option value="PERCENTAGE">Phần trăm (%)</option>
              </select>
            </div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Giá trị giảm *</label><input type="number" required value={vForm.discount_value} onChange={(e) => setVForm({ ...vForm, discount_value: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Giảm tối đa (nếu %)</label><input type="number" value={vForm.max_discount} onChange={(e) => setVForm({ ...vForm, max_discount: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Đơn tối thiểu (VNĐ)</label><input type="number" value={vForm.min_order_amount} onChange={(e) => setVForm({ ...vForm, min_order_amount: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Số ghế tối thiểu</label><input type="number" value={vForm.min_seat_count} onChange={(e) => setVForm({ ...vForm, min_seat_count: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Giới hạn lượt dùng</label><input type="number" value={vForm.max_usage} onChange={(e) => setVForm({ ...vForm, max_usage: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Hiệu lực từ *</label><input type="date" required value={vForm.valid_from} onChange={(e) => setVForm({ ...vForm, valid_from: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Hiệu lực đến *</label><input type="date" required value={vForm.valid_to} onChange={(e) => setVForm({ ...vForm, valid_to: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          </div>
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Mô tả điều kiện *</label><input required value={vForm.description} onChange={(e) => setVForm({ ...vForm, description: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <label className="flex items-center gap-2 text-xs font-semibold text-slate-700"><input type="checkbox" checked={vForm.exclude_peak_holidays} onChange={(e) => setVForm({ ...vForm, exclude_peak_holidays: e.target.checked })} /> Không áp dụng vào ngày lễ cao điểm</label>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setVOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Lưu voucher</button>
          </div>
        </form>
      </Modal>

      {/* Peak Holiday Modal */}
      <Modal open={hOpen} title="Thêm ngày lễ cao điểm" maxWidth="max-w-md" onClose={() => setHOpen(false)}>
        <form onSubmit={saveHoliday} className="space-y-4 text-sm">
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Tên dịp lễ *</label><input required value={hForm.name} onChange={(e) => setHForm({ ...hForm, name: e.target.value })} placeholder="Lễ Quốc Khánh" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Từ ngày *</label><input type="date" required value={hForm.start_date} onChange={(e) => setHForm({ ...hForm, start_date: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Đến ngày *</label><input type="date" required value={hForm.end_date} onChange={(e) => setHForm({ ...hForm, end_date: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          </div>
          <div><label className="mb-1 block text-xs font-bold text-slate-600">Ghi chú</label><input value={hForm.note} onChange={(e) => setHForm({ ...hForm, note: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setHOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Thêm ngày lễ</button>
          </div>
        </form>
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
