import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  ArrowRight,
  Bus,
  DollarSign,
  RefreshCw,
  Star,
  Ticket,
  Users
} from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from 'recharts';
import { api, getApiError } from '../lib/api';
import { formatCurrency, formatDateTime, TICKET_STATUS_META } from '../lib/format';
import { Badge, PageHeader } from '../components/Ui';

interface DashboardData {
  revenue: { total_revenue: number; today_revenue: number; refunded_volume: number };
  bookings: { total_bookings: number; confirmed_bookings: number; pending_bookings: number; cancelled_bookings: number; call_center_bookings: number };
  trips: { total_trips: number; running_trips: number; upcoming_trips: number; completed_trips: number; cancelled_trips: number };
  users: { customers: number; drivers: number; assistants: number; admins: number };
  buses: { total_buses: number; active_buses: number; maintenance_buses: number };
  occupancy: { total_seats: number; booked_seats: number; holding_seats: number; rate: number };
  revenue_chart: Array<{ label: string; date_iso: string; revenue: number; bookings_count: number }>;
  running_trips: Array<{
    id: number;
    trip_code: string;
    bus_class: string;
    departure_time: string;
    route_name: string;
    plate_number: string;
    seat_capacity: number;
    driver_name?: string;
    assistant_name?: string;
    booked_seats: number;
  }>;
  recent_bookings: Array<{
    id: number;
    booking_code: string;
    passenger_name: string;
    passenger_phone: string;
    total_amount: number;
    channel: string;
    status: string;
    ticket_status: 'DA_DAT' | 'DANG_DI' | 'DA_DI' | 'DA_HUY';
    created_at: string;
    route_name: string;
    departure_time: string;
    seat_codes: string[];
  }>;
  recent_reviews: Array<{
    id: number;
    rating: number;
    comment: string;
    staff_role: string;
    customer_name: string;
    staff_name: string;
    route_name: string;
    created_at: string;
  }>;
}

export const DashboardPage: React.FC = () => {
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.get('/admin/dashboard');
      setData(res.data.data);
    } catch (err) {
      setError(getApiError(err, 'Không thể tải dữ liệu tổng quan.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  if (loading && !data) {
    return <div className="py-16 text-center text-sm text-slate-500">Đang tải dữ liệu tổng quan từ PostgreSQL...</div>;
  }

  return (
    <div>
      <PageHeader
        title="Tổng quan hệ thống"
        subtitle="Theo dõi doanh thu, tình trạng chuyến xe, đơn vé và đánh giá thời gian thực từ database busapp"
        actions={
          <button
            onClick={load}
            className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-semibold text-slate-700 shadow-xs transition hover:bg-slate-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
            Làm mới
          </button>
        }
      />

      {error && (
        <div className="mb-6 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm font-medium text-rose-700">
          {error}
        </div>
      )}

      {data && (
        <>
          {/* KPI Cards */}
          <div className="mb-6 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Tổng doanh thu</span>
                <div className="rounded-xl bg-rose-50 p-2 text-[#C8102E]">
                  <DollarSign className="h-4 w-4" />
                </div>
              </div>
              <div className="mt-3 text-2xl font-extrabold text-slate-900">{formatCurrency(data.revenue.total_revenue)}</div>
              <div className="mt-1 text-xs text-slate-500">
                Hôm nay: <strong className="text-emerald-600">{formatCurrency(data.revenue.today_revenue)}</strong>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Đơn đặt vé</span>
                <div className="rounded-xl bg-emerald-50 p-2 text-emerald-600">
                  <Ticket className="h-4 w-4" />
                </div>
              </div>
              <div className="mt-3 text-2xl font-extrabold text-slate-900">{data.bookings.confirmed_bookings} <span className="text-sm font-semibold text-slate-400">/ {data.bookings.total_bookings}</span></div>
              <div className="mt-1 text-xs text-slate-500">
                Tổng đài: <strong>{data.bookings.call_center_bookings}</strong> • Đã huỷ: <strong className="text-rose-600">{data.bookings.cancelled_bookings}</strong>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Vận hành chuyến</span>
                <div className="rounded-xl bg-sky-50 p-2 text-sky-600">
                  <Activity className="h-4 w-4" />
                </div>
              </div>
              <div className="mt-3 flex items-baseline gap-2">
                <span className="text-2xl font-extrabold text-emerald-600">{data.trips.running_trips}</span>
                <span className="text-xs font-semibold text-slate-500">đang chạy</span>
              </div>
              <div className="mt-1 text-xs text-slate-500">
                Sắp chạy: <strong>{data.trips.upcoming_trips}</strong> • Hoàn thành: <strong>{data.trips.completed_trips}</strong>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Nhân sự & Đội xe</span>
                <div className="rounded-xl bg-violet-50 p-2 text-violet-600">
                  <Users className="h-4 w-4" />
                </div>
              </div>
              <div className="mt-3 text-2xl font-extrabold text-slate-900">
                {data.users.customers} <span className="text-sm font-medium text-slate-500">khách</span>
              </div>
              <div className="mt-1 text-xs text-slate-500">
                TX: <strong>{data.users.drivers}</strong> • PX: <strong>{data.users.assistants}</strong> • Xe: <strong>{data.buses.active_buses}/{data.buses.total_buses}</strong>
              </div>
            </div>
          </div>

          {/* Chart + Running Trips */}
          <div className="mb-6 grid gap-6 lg:grid-cols-3">
            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs lg:col-span-2">
              <div className="mb-4 flex items-center justify-between">
                <div>
                  <h2 className="text-base font-bold text-slate-900">Doanh thu 7 ngày gần nhất</h2>
                  <p className="text-xs text-slate-500">Tính theo các đơn đặt vé đã xác nhận (CONFIRMED)</p>
                </div>
                <Badge className="border-slate-200 bg-slate-50 text-slate-600">
                  Lấp đầy ghế: {data.occupancy.rate}% ({data.occupancy.booked_seats}/{data.occupancy.total_seats})
                </Badge>
              </div>
              <div className="h-64 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={data.revenue_chart}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                    <XAxis dataKey="label" tick={{ fontSize: 12, fill: '#64748b' }} axisLine={false} tickLine={false} />
                    <YAxis
                      tick={{ fontSize: 11, fill: '#64748b' }}
                      axisLine={false}
                      tickLine={false}
                      tickFormatter={(v) => `${Math.round(v / 1000)}k`}
                    />
                    <Tooltip
                      formatter={(val: number) => [formatCurrency(val), 'Doanh thu']}
                      contentStyle={{ borderRadius: 12, borderColor: '#e2e8f0', fontSize: 12 }}
                    />
                    <Bar dataKey="revenue" fill="#C8102E" radius={[8, 8, 0, 0]} maxBarSize={42} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
              <div className="mb-4 flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">Chuyến đang chạy</h2>
                <Link to="/trips" className="inline-flex items-center gap-1 text-xs font-semibold text-[#C8102E] hover:underline">
                  Điều phối <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>

              {data.running_trips.length === 0 ? (
                <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 py-12 text-center">
                  <Bus className="mb-2 h-8 w-8 text-slate-300" />
                  <div className="text-sm font-semibold text-slate-600">Chưa có chuyến đang chạy</div>
                  <p className="mt-1 text-xs text-slate-400">Khi tài xế bấm Bắt đầu trên app, chuyến sẽ hiện tại đây</p>
                </div>
              ) : (
                <div className="space-y-3">
                  {data.running_trips.map((t) => (
                    <div key={t.id} className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-3.5">
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-bold text-emerald-700">{t.trip_code} • {t.plate_number}</span>
                        <Badge className="border-emerald-300 bg-emerald-100 text-emerald-800">ĐANG CHẠY</Badge>
                      </div>
                      <div className="mt-1 font-bold text-slate-900">{t.route_name}</div>
                      <div className="mt-1 text-xs text-slate-600">
                        TX: {t.driver_name || '—'} • Ghế: <strong>{t.booked_seats}/{t.seat_capacity}</strong>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Recent Bookings + Recent Reviews */}
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs lg:col-span-2">
              <div className="mb-4 flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">Đơn đặt vé gần đây</h2>
                <Link to="/bookings" className="inline-flex items-center gap-1 text-xs font-semibold text-[#C8102E] hover:underline">
                  Xem tất cả <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead>
                    <tr className="border-b border-slate-100 text-xs font-semibold uppercase text-slate-500">
                      <th className="pb-3 pr-3">Mã đơn</th>
                      <th className="pb-3 pr-3">Hành khách</th>
                      <th className="pb-3 pr-3">Tuyến & Ghế</th>
                      <th className="pb-3 pr-3">Tổng tiền</th>
                      <th className="pb-3">Trạng thái</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {data.recent_bookings.map((b) => {
                      const st = TICKET_STATUS_META[b.ticket_status] || TICKET_STATUS_META.DA_DAT;
                      return (
                        <tr key={b.id} className="hover:bg-slate-50/70">
                          <td className="py-3 pr-3 font-mono text-xs font-bold text-slate-800">
                            {b.booking_code}
                            <div className="font-sans text-[11px] font-normal text-slate-400">{b.channel}</div>
                          </td>
                          <td className="py-3 pr-3">
                            <div className="font-semibold text-slate-900">{b.passenger_name}</div>
                            <div className="text-xs text-slate-500">{b.passenger_phone}</div>
                          </td>
                          <td className="py-3 pr-3">
                            <div className="font-medium text-slate-800">{b.route_name}</div>
                            <div className="text-xs text-slate-500">Ghế: {b.seat_codes.join(', ') || '—'} • {formatDateTime(b.departure_time)}</div>
                          </td>
                          <td className="py-3 pr-3 font-bold text-slate-900">{formatCurrency(b.total_amount)}</td>
                          <td className="py-3">
                            <Badge className={st.cls}>{st.label}</Badge>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
              <div className="mb-4 flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">Đánh giá mới nhất</h2>
                <Link to="/reviews" className="inline-flex items-center gap-1 text-xs font-semibold text-[#C8102E] hover:underline">
                  Quản lý <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>
              <div className="space-y-3">
                {data.recent_reviews.length === 0 ? (
                  <p className="text-xs text-slate-400">Chưa có đánh giá nào.</p>
                ) : (
                  data.recent_reviews.map((rv) => (
                    <div key={rv.id} className="rounded-xl border border-slate-100 bg-slate-50/70 p-3.5">
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-bold text-slate-800">
                          {rv.staff_role === 'TAI_XE' ? 'Tài xế' : 'Phụ xe'}: {rv.staff_name}
                        </span>
                        <span className="inline-flex items-center gap-1 text-xs font-bold text-amber-500">
                          <Star className="h-3.5 w-3.5 fill-amber-400" /> {rv.rating}/5
                        </span>
                      </div>
                      <p className="mt-1.5 text-xs text-slate-600 line-clamp-2">"{rv.comment || 'Không có bình luận'}"</p>
                      <div className="mt-1.5 text-[11px] text-slate-400">
                        {rv.customer_name} • {rv.route_name}
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
};
