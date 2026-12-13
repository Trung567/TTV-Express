export function formatCurrency(amount: number | null | undefined): string {
  const val = Number(amount || 0);
  return `${Math.round(val).toLocaleString('vi-VN')}đ`;
}

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const mo = String(d.getMonth() + 1).padStart(2, '0');
  return `${hh}:${mm} • ${dd}/${mo}/${d.getFullYear()}`;
}

export function formatDateOnly(iso: string | null | undefined): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  const dd = String(d.getDate()).padStart(2, '0');
  const mo = String(d.getMonth() + 1).padStart(2, '0');
  return `${dd}/${mo}/${d.getFullYear()}`;
}

export function toDateInput(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return String(iso).slice(0, 10);
  const dd = String(d.getDate()).padStart(2, '0');
  const mo = String(d.getMonth() + 1).padStart(2, '0');
  return `${d.getFullYear()}-${mo}-${dd}`;
}

export function toDateTimeLocal(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const yyyy = d.getFullYear();
  const mo = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  return `${yyyy}-${mo}-${dd}T${hh}:${mm}`;
}

export const TRIP_STATUS_META: Record<string, { label: string; cls: string }> = {
  DA_NHAN: { label: 'Đã phân công', cls: 'bg-sky-50 text-sky-700 border-sky-200' },
  DANG_CHAY: { label: 'Đang chạy', cls: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  HOAN_THANH: { label: 'Hoàn thành', cls: 'bg-slate-100 text-slate-700 border-slate-200' },
  HUY: { label: 'Đã hủy', cls: 'bg-rose-50 text-rose-700 border-rose-200' }
};

export const TICKET_STATUS_META: Record<string, { label: string; cls: string }> = {
  DA_DAT: { label: 'Đã đặt', cls: 'bg-sky-50 text-sky-700 border-sky-200' },
  DANG_DI: { label: 'Đang đi', cls: 'bg-emerald-50 text-emerald-700 border-emerald-200' },
  DA_DI: { label: 'Đã đi', cls: 'bg-slate-100 text-slate-700 border-slate-200' },
  DA_HUY: { label: 'Đã huỷ', cls: 'bg-rose-50 text-rose-700 border-rose-200' }
};

export function addMinutesToHHMM(baseIso: string | null | undefined, offsetMinutes: number): string {
  if (!baseIso) return '00:00';
  const d = new Date(baseIso);
  if (Number.isNaN(d.getTime())) return '00:00';
  const t = new Date(d.getTime() + Number(offsetMinutes || 0) * 60000);
  return `${String(t.getHours()).padStart(2, '0')}:${String(t.getMinutes()).padStart(2, '0')}`;
}

export function diffMinutesFromBase(baseIso: string, hhmm: string): number {
  const d = new Date(baseIso);
  const [h, m] = hhmm.split(':').map((x) => parseInt(x, 10));
  if (Number.isNaN(d.getTime()) || Number.isNaN(h) || Number.isNaN(m)) return 0;
  const baseMins = d.getHours() * 60 + d.getMinutes();
  let targetMins = h * 60 + m;
  if (targetMins < baseMins) targetMins += 24 * 60;
  return targetMins - baseMins;
}

export const ROLE_META: Record<string, { label: string; cls: string }> = {
  KHACH_HANG: { label: 'Khách hàng', cls: 'bg-slate-100 text-slate-700 border-slate-200' },
  TAI_XE: { label: 'Tài xế', cls: 'bg-sky-50 text-sky-700 border-sky-200' },
  PHU_XE: { label: 'Phụ xe', cls: 'bg-violet-50 text-violet-700 border-violet-200' },
  DIEU_HANH: { label: 'Điều hành / Admin', cls: 'bg-rose-50 text-rose-700 border-rose-200' }
};

export const TIER_LABEL: Record<string, string> = {
  CHUA_XEP_HANG: 'Chưa xếp hạng',
  BAC: 'Hạng Bạc',
  VANG: 'Hạng Vàng',
  KIM_CUONG: 'Kim Cương'
};
