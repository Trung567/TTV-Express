import React, { useEffect, useState } from 'react';
import { Edit3, KeyRound, Lock, Plus, Search, Unlock } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { ROLE_META } from '../lib/format';
import type { User } from '../types';
import { Badge, Modal, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

export const UsersPage: React.FC = () => {
  const [users, setUsers] = useState<User[]>([]);
  const [loading, setLoading] = useState(true);
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [createOpen, setCreateOpen] = useState(false);
  const [cForm, setCForm] = useState({ name: '', phone: '', email: '', password: '', role: 'TAI_XE', driver_license: '', membership_tier: 'CHUA_XEP_HANG' });

  const [editUser, setEditUser] = useState<User | null>(null);
  const [eForm, setEForm] = useState({ name: '', phone: '', email: '', role: 'KHACH_HANG', driver_license: '', membership_tier: 'CHUA_XEP_HANG', qualifying_trips_6m: '0', is_active: true });

  const [resetTarget, setResetTarget] = useState<User | null>(null);
  const [newPassword, setNewPassword] = useState('123456');

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    setLoading(true);
    try {
      const res = await api.get('/admin/users', { params: { role: roleFilter, search: search || undefined } });
      setUsers(res.data.data || []);
      setPage(1);
    } catch (err) {
      showToast('error', getApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, [roleFilter]);

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/admin/users', cForm);
      setCreateOpen(false);
      setCForm({ name: '', phone: '', email: '', password: '', role: 'TAI_XE', driver_license: '', membership_tier: 'CHUA_XEP_HANG' });
      showToast('success', 'Đã tạo tài khoản mới thành công.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const openEdit = (u: User) => {
    setEditUser(u);
    setEForm({
      name: u.name, phone: u.phone, email: u.email, role: u.role,
      driver_license: u.driver_license || '', membership_tier: u.membership_tier,
      qualifying_trips_6m: String(u.qualifying_trips_6m), is_active: u.is_active
    });
  };

  const handleEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editUser) return;
    try {
      await api.put(`/admin/users/${editUser.id}`, { ...eForm, qualifying_trips_6m: Number(eForm.qualifying_trips_6m) });
      setEditUser(null);
      showToast('success', 'Đã cập nhật thông tin người dùng.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const toggleLock = async (u: User) => {
    try {
      await api.put(`/admin/users/${u.id}`, { is_active: !u.is_active });
      showToast('success', `${!u.is_active ? 'Đã mở khóa' : 'Đã khóa'} tài khoản ${u.name}.`);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const handleResetPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!resetTarget) return;
    try {
      const res = await api.post(`/admin/users/${resetTarget.id}/reset-password`, { new_password: newPassword });
      setResetTarget(null);
      showToast('success', res.data.message);
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Nhân sự & Khách hàng"
        subtitle="Tạo tài khoản Tài xế / Phụ xe / Điều hành, quản lý hạng thành viên, khóa tài khoản và cấp lại mật khẩu"
        actions={
          <button onClick={() => setCreateOpen(true)} className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2 text-xs font-bold text-white hover:bg-[#a60c25]">
            <Plus className="h-4 w-4" /> Thêm tài khoản
          </button>
        }
      />

      <div className="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
        <div className="flex flex-wrap gap-1.5">
          {[
            { id: 'ALL', label: 'Tất cả' },
            { id: 'KHACH_HANG', label: 'Khách hàng' },
            { id: 'TAI_XE', label: 'Tài xế' },
            { id: 'PHU_XE', label: 'Phụ xe' },
            { id: 'DIEU_HANH', label: 'Điều hành' }
          ].map((tab) => (
            <button
              key={tab.id}
              onClick={() => setRoleFilter(tab.id)}
              className={`rounded-xl px-3.5 py-1.5 text-xs font-bold transition ${
                roleFilter === tab.id ? 'bg-[#C8102E] text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-2">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && load()}
              placeholder="Tìm tên, SĐT, email..."
              className="rounded-xl border border-slate-200 bg-slate-50 py-1.5 pl-9 pr-3 text-sm outline-none focus:border-[#C8102E] focus:bg-white"
            />
          </div>
          <button onClick={load} className="rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-bold text-white">Tìm</button>
        </div>
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs font-bold uppercase text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Người dùng</th>
                <th className="px-4 py-3.5">Vai trò</th>
                <th className="px-4 py-3.5">Trạng thái</th>
                <th className="px-4 py-3.5 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr><td colSpan={4} className="px-4 py-10 text-center text-slate-400">Đang tải danh sách người dùng...</td></tr>
              ) : (
                paginate(users, page, 10).map((u) => {
                  const rm = ROLE_META[u.role] || ROLE_META.KHACH_HANG;
                  return (
                    <tr key={u.id} className="hover:bg-slate-50/80">
                      <td className="px-4 py-3.5">
                        <div className="font-bold text-slate-900">{u.name}</div>
                        <div className="text-xs text-slate-500">{u.phone} • {u.email}</div>
                      </td>
                      <td className="px-4 py-3.5"><Badge className={rm.cls}>{rm.label}</Badge></td>
                      <td className="px-4 py-3.5">
                        <Badge className={u.is_active ? 'border-emerald-200 bg-emerald-50 text-emerald-700' : 'border-rose-200 bg-rose-50 text-rose-700'}>
                          {u.is_active ? 'Hoạt động' : 'Đang khóa'}
                        </Badge>
                      </td>
                      <td className="px-4 py-3.5 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button onClick={() => openEdit(u)} title="Chỉnh sửa" className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-sky-400 hover:text-sky-600"><Edit3 className="h-4 w-4" /></button>
                          <button onClick={() => { setResetTarget(u); setNewPassword('123456'); }} title="Cấp lại mật khẩu" className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-amber-400 hover:text-amber-600"><KeyRound className="h-4 w-4" /></button>
                          <button onClick={() => toggleLock(u)} title={u.is_active ? 'Khóa tài khoản' : 'Mở khóa'} className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:border-rose-400 hover:text-rose-600">
                            {u.is_active ? <Lock className="h-4 w-4" /> : <Unlock className="h-4 w-4" />}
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

      <Pagination page={page} totalItems={users.length} pageSize={10} onPageChange={setPage} />

      {/* Create User Modal */}
      <Modal open={createOpen} title="Thêm tài khoản mới" onClose={() => setCreateOpen(false)}>
        <form onSubmit={handleCreate} className="space-y-4 text-sm">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Họ tên *</label><input required value={cForm.name} onChange={(e) => setCForm({ ...cForm, name: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Vai trò</label>
              <select value={cForm.role} onChange={(e) => setCForm({ ...cForm, role: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="TAI_XE">Tài xế (TAI_XE)</option>
                <option value="PHU_XE">Phụ xe (PHU_XE)</option>
                <option value="DIEU_HANH">Điều hành / Admin (DIEU_HANH)</option>
                <option value="KHACH_HANG">Khách hàng (KHACH_HANG)</option>
              </select>
            </div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Số điện thoại (10 số) *</label><input required value={cForm.phone} onChange={(e) => setCForm({ ...cForm, phone: e.target.value })} placeholder="09xxxxxxxx" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Email *</label><input required type="email" value={cForm.email} onChange={(e) => setCForm({ ...cForm, email: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Mật khẩu *</label><input required type="password" value={cForm.password} onChange={(e) => setCForm({ ...cForm, password: e.target.value })} placeholder="Tối thiểu 6 ký tự" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            {cForm.role === 'TAI_XE' && (
              <div><label className="mb-1 block text-xs font-bold text-slate-600">Số bằng lái xe</label><input value={cForm.driver_license} onChange={(e) => setCForm({ ...cForm, driver_license: e.target.value })} placeholder="E-123456" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            )}
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setCreateOpen(false)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Tạo tài khoản</button>
          </div>
        </form>
      </Modal>

      {/* Edit User Modal */}
      <Modal open={!!editUser} title={`Cập nhật tài khoản: ${editUser?.name || ''}`} onClose={() => setEditUser(null)}>
        <form onSubmit={handleEdit} className="space-y-4 text-sm">
          <div className="grid gap-3 sm:grid-cols-2">
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Họ tên</label><input required value={eForm.name} onChange={(e) => setEForm({ ...eForm, name: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Vai trò</label>
              <select value={eForm.role} onChange={(e) => setEForm({ ...eForm, role: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="KHACH_HANG">Khách hàng</option>
                <option value="TAI_XE">Tài xế</option>
                <option value="PHU_XE">Phụ xe</option>
                <option value="DIEU_HANH">Điều hành / Admin</option>
              </select>
            </div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Số điện thoại</label><input required value={eForm.phone} onChange={(e) => setEForm({ ...eForm, phone: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Email</label><input required value={eForm.email} onChange={(e) => setEForm({ ...eForm, email: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Hạng thành viên</label>
              <select value={eForm.membership_tier} onChange={(e) => setEForm({ ...eForm, membership_tier: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <option value="CHUA_XEP_HANG">Chưa xếp hạng</option>
                <option value="BAC">Hạng Bạc</option>
                <option value="VANG">Hạng Vàng</option>
                <option value="KIM_CUONG">Kim Cương</option>
              </select>
            </div>
            <div><label className="mb-1 block text-xs font-bold text-slate-600">Số chuyến tích lũy (6T)</label><input type="number" value={eForm.qualifying_trips_6m} onChange={(e) => setEForm({ ...eForm, qualifying_trips_6m: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
            <div className="sm:col-span-2"><label className="mb-1 block text-xs font-bold text-slate-600">Số bằng lái (nếu là Tài xế)</label><input value={eForm.driver_license} onChange={(e) => setEForm({ ...eForm, driver_license: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" /></div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setEditUser(null)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Lưu thay đổi</button>
          </div>
        </form>
      </Modal>

      {/* Reset Password Modal */}
      <Modal open={!!resetTarget} title={`Cấp lại mật khẩu: ${resetTarget?.name || ''}`} subtitle="Hỗ trợ xử lý yêu cầu Quên mật khẩu qua tổng đài 1900 6067" maxWidth="max-w-md" onClose={() => setResetTarget(null)}>
        <form onSubmit={handleResetPassword} className="space-y-4 text-sm">
          <div>
            <label className="mb-1 block text-xs font-bold text-slate-600">Mật khẩu mới *</label>
            <input required minLength={6} value={newPassword} onChange={(e) => setNewPassword(e.target.value)} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2" />
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setResetTarget(null)} className="rounded-xl border border-slate-200 px-4 py-2 text-xs font-bold text-slate-600">Hủy</button>
            <button type="submit" className="rounded-xl bg-[#C8102E] px-5 py-2 text-xs font-bold text-white">Đặt lại mật khẩu</button>
          </div>
        </form>
      </Modal>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
