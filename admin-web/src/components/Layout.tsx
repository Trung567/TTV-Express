import React, { useEffect, useState } from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import {
  Bus,
  CalendarClock,
  CalendarDays,
  LayoutDashboard,
  LogOut,
  MapPin,
  Menu,
  MessageSquare,
  Bell,
  Ticket,
  TicketPercent,
  Users,
  X
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { api } from '../lib/api';

const NAV_ITEMS = [
  { to: '/', label: 'Tổng quan', icon: LayoutDashboard, end: true },
  { to: '/trips', label: 'Điều phối chuyến xe', icon: CalendarClock },
  { to: '/staff-schedule', label: 'Lịch Tài xế & Phụ xe', icon: CalendarDays },
  { to: '/bookings', label: 'Đơn vé & Tổng đài', icon: Ticket },
  { to: '/chat', label: 'Hỗ trợ khách hàng', icon: MessageSquare, hasChatBadge: true },
  { to: '/routes', label: 'Tuyến & Điểm dừng', icon: MapPin },
  { to: '/buses', label: 'Quản lý Đội xe', icon: Bus },
  { to: '/users', label: 'Nhân sự & Khách hàng', icon: Users },
  { to: '/vouchers', label: 'Voucher & Ngày lễ', icon: TicketPercent },
  { to: '/reviews', label: 'Đánh giá & Thông báo', icon: Bell }
];

export const Layout: React.FC = () => {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [dbConnected, setDbConnected] = useState<boolean | null>(null);
  const [unreadChats, setUnreadChats] = useState(0);

  useEffect(() => {
    let mounted = true;
    const checkConnection = async () => {
      try {
        await api.get('/routes');
        if (mounted) setDbConnected(true);
      } catch {
        if (mounted) setDbConnected(false);
      }
    };
    const checkUnreadChats = async () => {
      try {
        const res = await api.get('/chat/admin/unread-count');
        if (mounted) setUnreadChats(Number(res.data?.data?.unread_count || 0));
      } catch {
        // Bỏ qua lỗi tạm thời
      }
    };
    checkConnection();
    checkUnreadChats();
    const timer = setInterval(checkConnection, 30000);
    const chatTimer = setInterval(checkUnreadChats, 5000);
    return () => {
      mounted = false;
      clearInterval(timer);
      clearInterval(chatTimer);
    };
  }, []);

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  const sidebarContent = (
    <div className="flex h-full flex-col bg-slate-950 text-slate-200">
      <div className="flex items-center gap-3 border-b border-slate-800/80 px-5 py-5">
        <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[#C8102E] text-white shadow-lg shadow-rose-950/40">
          <Bus className="h-5 w-5" />
        </div>
        <div className="min-w-0">
          <div className="text-base font-extrabold tracking-tight text-white">TTV Express Admin</div>
          <div className="truncate text-[11px] font-medium text-slate-400">Hệ thống Điều hành Nhà xe</div>
        </div>
      </div>

      <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-4">
        {NAV_ITEMS.map(({ to, label, icon: Icon, end, hasChatBadge }) => (
          <NavLink
            key={to}
            to={to}
            end={end}
            onClick={() => setMobileOpen(false)}
            className={({ isActive }) =>
              `flex items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm font-medium transition ${
                isActive
                  ? 'bg-[#C8102E] text-white shadow-md shadow-rose-950/30'
                  : 'text-slate-300 hover:bg-slate-900 hover:text-white'
              }`
            }
          >
            <Icon className="h-4 w-4 shrink-0" />
            <span className="flex-1 truncate">{label}</span>
            {hasChatBadge && unreadChats > 0 && (
              <span className="flex h-5 min-w-5 items-center justify-center rounded-full bg-rose-500 px-1.5 text-[10px] font-bold text-white">
                {unreadChats > 99 ? '99+' : unreadChats}
              </span>
            )}
          </NavLink>
        ))}
      </nav>

      <div className="border-t border-slate-800/80 p-4">
        <div className="mb-3 flex items-center gap-3 rounded-xl bg-slate-900/90 px-3 py-2.5">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-rose-500/20 text-sm font-bold text-rose-300">
            {user?.name?.charAt(0) || 'A'}
          </div>
          <div className="min-w-0 flex-1">
            <div className="truncate text-xs font-bold text-white">{user?.name || 'Quản trị viên'}</div>
            <div className="truncate text-[11px] text-slate-400">{user?.email || user?.phone}</div>
          </div>
        </div>
        <button
          onClick={handleLogout}
          className="flex w-full items-center justify-center gap-2 rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs font-semibold text-slate-300 transition hover:border-rose-500/40 hover:bg-rose-950/40 hover:text-rose-200"
        >
          <LogOut className="h-3.5 w-3.5" />
          Đăng xuất
        </button>
      </div>
    </div>
  );

  return (
    <div className="flex min-h-screen bg-slate-50">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 lg:block sticky top-0 h-screen">
        {sidebarContent}
      </aside>

      {/* Mobile Drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div className="w-64 shrink-0">{sidebarContent}</div>
          <div className="flex-1 bg-slate-900/50 backdrop-blur-xs" onClick={() => setMobileOpen(false)}>
            <button
              onClick={() => setMobileOpen(false)}
              className="m-4 rounded-full bg-white/90 p-2 text-slate-700 shadow"
            >
              <X className="h-5 w-5" />
            </button>
          </div>
        </div>
      )}

      {/* Main Content */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-14 items-center justify-between border-b border-slate-200 bg-white/90 px-4 backdrop-blur-md lg:px-8">
          <div className="flex items-center gap-3">
            <button
              onClick={() => setMobileOpen(true)}
              className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 lg:hidden"
            >
              <Menu className="h-5 w-5" />
            </button>
            <div className="flex items-center gap-2 text-xs font-semibold text-slate-700">
              <span>Kết nối Server:</span>
              <span
                title={dbConnected === true ? 'Đã kết nối PostgreSQL' : dbConnected === false ? 'Mất kết nối Server / PostgreSQL' : 'Đang kiểm tra kết nối...'}
                className={`h-2.5 w-2.5 rounded-full ${
                  dbConnected === true
                    ? 'bg-emerald-500 shadow-[0_0_8px_rgba(16,185,129,0.7)]'
                    : dbConnected === false
                      ? 'bg-rose-500 shadow-[0_0_8px_rgba(244,63,94,0.7)]'
                      : 'bg-amber-400 animate-pulse'
                }`}
              />
            </div>
          </div>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 p-4 lg:p-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
};
