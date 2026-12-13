export interface User {
  id: number;
  name: string;
  phone: string;
  email: string;
  role: 'KHACH_HANG' | 'TAI_XE' | 'PHU_XE' | 'DIEU_HANH';
  driver_license?: string | null;
  membership_tier: 'CHUA_XEP_HANG' | 'BAC' | 'VANG' | 'KIM_CUONG';
  qualifying_trips_6m: number;
  total_hours_driven: number;
  total_trips_completed: number;
  total_trips_assisted: number;
  on_time_rate: number;
  is_active: boolean;
  created_at?: string;
  confirmed_bookings_count?: number;
  avg_rating?: number;
}

export interface Bus {
  id: number;
  plate_number: string;
  bus_class: 'THUONG' | 'VIP';
  seat_capacity: number;
  seat_floors: number;
  model_name: string;
  status: 'ACTIVE' | 'MAINTENANCE' | 'INACTIVE';
  trips_count?: number;
  created_at?: string;
}

export interface RouteStop {
  id: number;
  route_id: number;
  stop_name: string;
  address: string;
  stop_order: number;
  estimated_offset_minutes: number;
  pickup_allowed: boolean;
  dropoff_allowed: boolean;
}

export interface RouteItem {
  id: number;
  code: string;
  name: string;
  origin_province: string;
  destination_province: string;
  origin: string;
  destination: string;
  direction: 'OUTBOUND' | 'INBOUND';
  distance_km: number;
  estimated_duration_minutes: number;
  base_price_thuong: number;
  base_price_vip: number;
  is_active: boolean;
  trips_count?: number;
  stops: RouteStop[];
}

export interface TripItem {
  id: number;
  trip_code: string;
  route_id: number;
  bus_id: number;
  driver_id: number | null;
  assistant_id: number | null;
  bus_class: 'THUONG' | 'VIP';
  departure_time: string;
  arrival_time: string;
  actual_departure_time?: string | null;
  actual_arrival_time?: string | null;
  price: number;
  status: 'CHO_NHAN' | 'DA_NHAN' | 'DANG_CHAY' | 'HOAN_THANH' | 'HUY';
  cancellation_reason?: string | null;
  route_name: string;
  route_code?: string;
  origin?: string;
  destination?: string;
  plate_number: string;
  seat_capacity: number;
  model_name?: string;
  driver_name?: string | null;
  driver_phone?: string | null;
  assistant_name?: string | null;
  assistant_phone?: string | null;
  booked_seats: number;
  holding_seats: number;
  trip_revenue?: number;
}

export interface TripSeatDetail {
  id: number;
  seat_code: string;
  seat_floor: number;
  seat_number: number;
  status: 'TRONG' | 'DANG_GIU' | 'DA_DAT';
  hold_expires_at?: string | null;
  held_by_name?: string | null;
  ticket_id?: number | null;
  ticket_code?: string | null;
  passenger_name?: string | null;
  passenger_phone?: string | null;
  is_picked_up?: boolean | null;
  picked_up_at?: string | null;
  is_dropped_off?: boolean | null;
  dropped_off_at?: string | null;
  ticket_status?: string | null;
  booking_id?: number | null;
  booking_code?: string | null;
  channel?: string | null;
}

export interface BookingItem {
  id: number;
  booking_code: string;
  user_id: number;
  trip_id: number;
  passenger_name: string;
  passenger_phone: string;
  passenger_email?: string | null;
  passenger_note?: string | null;
  original_amount: number;
  voucher_code?: string | null;
  discount_amount: number;
  total_amount: number;
  channel: 'ONLINE' | 'TONG_DAI' | 'DOC_DUONG';
  status: 'PENDING_PAYMENT' | 'CONFIRMED' | 'CANCELLED' | 'REFUNDED';
  ticket_status: 'DA_DAT' | 'DANG_DI' | 'DA_DI' | 'DA_HUY';
  seat_exchange_count: number;
  created_at: string;
  trip_code: string;
  departure_time: string;
  arrival_time: string;
  bus_class: 'THUONG' | 'VIP';
  trip_status: string;
  route_name: string;
  plate_number: string;
  pickup_stop_name?: string | null;
  dropoff_stop_name?: string | null;
  seat_codes: string[];
  all_picked_up?: boolean;
  all_dropped_off?: boolean;
  payment_method?: string | null;
}

export interface VoucherItem {
  id: number;
  code: string;
  title: string;
  description: string;
  category: 'MEMBERSHIP' | 'NEW_CUSTOMER' | 'ORDER_CONDITION';
  required_tier?: string | null;
  discount_type: 'FIXED_AMOUNT' | 'PERCENTAGE';
  discount_value: number;
  max_discount?: number | null;
  min_order_amount: number;
  min_seat_count: number;
  valid_from: string;
  valid_to: string;
  exclude_peak_holidays: boolean;
  max_usage: number;
  used_count: number;
  is_active: boolean;
}

export interface PeakHoliday {
  id: number;
  name: string;
  start_date: string;
  end_date: string;
  note?: string | null;
}

export interface ReviewItem {
  id: number;
  trip_id: number;
  ticket_id?: number | null;
  staff_role: 'TAI_XE' | 'PHU_XE';
  rating: number;
  comment: string;
  created_at: string;
  customer_name: string;
  customer_phone: string;
  staff_name: string;
  staff_phone: string;
  route_name: string;
  trip_code: string;
  departure_time: string;
}

export interface NotificationItem {
  id: number;
  user_id: number;
  user_name: string;
  user_phone: string;
  user_role: string;
  category_tag: string;
  title: string;
  message: string;
  is_unread: boolean;
  action_type: string;
  created_at: string;
}
