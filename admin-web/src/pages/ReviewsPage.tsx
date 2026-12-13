import React, { useEffect, useState } from 'react';
import { Bell, Send, Star, Trash2 } from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { formatDateTime } from '../lib/format';
import type { NotificationItem, ReviewItem } from '../types';
import { Badge, PageHeader, paginate, Pagination, ToastBanner } from '../components/Ui';

export const ReviewsPage: React.FC = () => {
  const [reviews, setReviews] = useState<ReviewItem[]>([]);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [ratingFilter, setRatingFilter] = useState('ALL');
  const [rPage, setRPage] = useState(1);
  const [nPage, setNPage] = useState(1);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [bForm, setBForm] = useState({
    target_type: 'ROLE',
    target_role: 'KHACH_HANG',
    category_tag: 'Thông báo nhà xe',
    title: '',
    message: '',
    action_type: 'NONE'
  });

  const showToast = (type: 'success' | 'error', text: string) => {
    setToast({ type, text });
    setTimeout(() => setToast(null), 4000);
  };

  const load = async () => {
    try {
      const [rRes, nRes] = await Promise.all([
        api.get('/admin/reviews', { params: { staff_role: roleFilter, rating: ratingFilter } }),
        api.get('/admin/notifications')
      ]);
      setReviews(rRes.data.data || []);
      setNotifications(nRes.data.data || []);
      setRPage(1);
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  useEffect(() => {
    load();
  }, [roleFilter, ratingFilter]);

  const deleteReview = async (id: number) => {
    if (!window.confirm('Xóa đánh giá này?')) return;
    try {
      await api.delete(`/admin/reviews/${id}`);
      showToast('success', 'Đã xóa đánh giá.');
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  const sendBroadcast = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const res = await api.post('/admin/notifications/broadcast', bForm);
      setBForm({ ...bForm, title: '', message: '' });
      showToast('success', res.data.message);
      load();
    } catch (err) {
      showToast('error', getApiError(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Đánh giá Nhân sự & Gửi Thông báo"
        subtitle="Theo dõi chất lượng phục vụ của Tài xế/Phụ xe và gửi thông báo trực tiếp tới app người dùng"
      />

      <div className="grid gap-6 lg:grid-cols-5">
        {/* Left: Reviews */}
        <div className="space-y-4 lg:col-span-3">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
            <h2 className="text-base font-bold text-slate-900">Đánh giá từ khách hàng ({reviews.length})</h2>
            <div className="flex gap-2">
              <select value={roleFilter} onChange={(e) => setRoleFilter(e.target.value)} className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold">
                <option value="ALL">Tài xế & Phụ xe</option>
                <option value="TAI_XE">Chỉ Tài xế</option>
                <option value="PHU_XE">Chỉ Phụ xe</option>
              </select>
              <select value={ratingFilter} onChange={(e) => setRatingFilter(e.target.value)} className="rounded-xl border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold">
                <option value="ALL">Mọi số sao</option>
                <option value="5">5 sao</option>
                <option value="4">4 sao</option>
                <option value="3">3 sao</option>
                <option value="2">2 sao</option>
                <option value="1">1 sao</option>
              </select>
            </div>
          </div>

          <div className="space-y-3">
            {reviews.length === 0 ? (
              <div className="rounded-2xl border border-dashed border-slate-200 bg-white py-12 text-center text-sm text-slate-400">
                Chưa có đánh giá phù hợp.
              </div>
            ) : (
              paginate(reviews, rPage, 10).map((r) => (
                <div key={r.id} className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs">
                  <div className="flex items-start justify-between gap-3">
                    <div>
                      <div className="flex items-center gap-2">
                        <Badge className={r.staff_role === 'TAI_XE' ? 'border-sky-200 bg-sky-50 text-sky-700' : 'border-violet-200 bg-violet-50 text-violet-700'}>
                          {r.staff_role === 'TAI_XE' ? 'Tài xế' : 'Phụ xe'}
                        </Badge>
                        <span className="font-bold text-slate-900">{r.staff_name}</span>
                        <span className="inline-flex items-center gap-0.5 text-xs font-extrabold text-amber-500">
                          <Star className="h-3.5 w-3.5 fill-amber-400" /> {r.rating}/5
                        </span>
                      </div>
                      <p className="mt-2 text-sm text-slate-700">"{r.comment || 'Không có nội dung bình luận'}"</p>
                      <div className="mt-2 text-xs text-slate-400">
                        Khách: <strong className="text-slate-600">{r.customer_name}</strong> ({r.customer_phone}) • Tuyến {r.route_name} • {formatDateTime(r.created_at)}
                      </div>
                    </div>
                    <button onClick={() => deleteReview(r.id)} className="rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600">
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                </div>
              ))
            )}
            <Pagination page={rPage} totalItems={reviews.length} pageSize={10} onPageChange={setRPage} />
          </div>
        </div>

        {/* Right: Broadcast Notification + History */}
        <div className="space-y-4 lg:col-span-2">
          <form onSubmit={sendBroadcast} className="space-y-3.5 rounded-2xl border border-slate-200 bg-white p-5 shadow-xs text-sm">
            <div className="flex items-center gap-2">
              <div className="rounded-xl bg-rose-50 p-2 text-[#C8102E]"><Bell className="h-4 w-4" /></div>
              <div>
                <h2 className="text-base font-bold text-slate-900">Gửi Thông báo tới App</h2>
                <p className="text-xs text-slate-500">Thông báo sẽ hiện ngay ở tab Thông báo trên Android</p>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="mb-1 block text-xs font-bold text-slate-600">Nhóm người nhận</label>
                <select value={bForm.target_role} onChange={(e) => setBForm({ ...bForm, target_role: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs">
                  <option value="KHACH_HANG">Tất cả Khách hàng</option>
                  <option value="TAI_XE">Tất cả Tài xế</option>
                  <option value="PHU_XE">Tất cả Phụ xe</option>
                  <option value="ALL">Toàn bộ người dùng</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block text-xs font-bold text-slate-600">Hành động khi bấm</label>
                <select value={bForm.action_type} onChange={(e) => setBForm({ ...bForm, action_type: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs">
                  <option value="NONE">Chỉ đọc</option>
                  <option value="OPEN_TICKETS">Mở Vé của tôi</option>
                  <option value="OPEN_MEMBERSHIP">Mở Hạng thành viên</option>
                  <option value="OPEN_SCHEDULE">Mở Lịch phân công</option>
                </select>
              </div>
            </div>

            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Nhãn phân loại</label>
              <input value={bForm.category_tag} onChange={(e) => setBForm({ ...bForm, category_tag: e.target.value })} className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs" />
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Tiêu đề *</label>
              <input required value={bForm.title} onChange={(e) => setBForm({ ...bForm, title: e.target.value })} placeholder="VD: Khuyến mãi cuối năm giảm 25.000đ" className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs" />
            </div>
            <div>
              <label className="mb-1 block text-xs font-bold text-slate-600">Nội dung *</label>
              <textarea required rows={3} value={bForm.message} onChange={(e) => setBForm({ ...bForm, message: e.target.value })} placeholder="Nhập nội dung thông báo..." className="w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs" />
            </div>
            <button type="submit" className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#C8102E] py-2.5 text-xs font-bold text-white hover:bg-[#a60c25]">
              <Send className="h-3.5 w-3.5" /> Gửi thông báo ngay
            </button>
          </form>

          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
            <h3 className="mb-3 text-sm font-bold text-slate-900">Thông báo gần đây ({notifications.length})</h3>
            <div className="space-y-2.5">
              {paginate(notifications, nPage, 10).map((n) => (
                <div key={n.id} className="rounded-xl border border-slate-100 bg-slate-50/70 p-3 text-xs">
                  <div className="flex items-center justify-between text-[11px] font-semibold text-[#C8102E]">
                    <span>{n.category_tag}</span>
                    <span className="text-slate-400">{n.user_name} ({n.user_role})</span>
                  </div>
                  <div className="mt-1 font-bold text-slate-900">{n.title}</div>
                  <div className="mt-0.5 text-slate-600">{n.message}</div>
                </div>
              ))}
            </div>
            <Pagination page={nPage} totalItems={notifications.length} pageSize={10} onPageChange={setNPage} />
          </div>
        </div>
      </div>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
