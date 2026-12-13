import React from 'react';
import { formatCurrency } from '../lib/format';
import type { TripSeatDetail } from '../types';

interface AppSeatMapProps {
  seats: TripSeatDetail[];
  mode: 'booking' | 'inspect';
  price?: number;
  selectedSeats?: string[];
  onToggleSeat?: (seatCode: string) => void;
  onInspectSeat?: (seat: TripSeatDetail) => void;
}

/**
 * Sơ đồ ghế 2 dãy A / B có vạch ngăn giữa — thiết kế đồng nhất 100% với App Android (SeatSelectionActivity / DriverShiftDetailActivity)
 */
export const AppSeatMap: React.FC<AppSeatMapProps> = ({
  seats,
  mode,
  price = 0,
  selectedSeats = [],
  onToggleSeat,
  onInspectSeat
}) => {
  const leftSeats = seats.filter((s) => s.seat_floor === 1 || s.seat_code.startsWith('A'));
  const rightSeats = seats.filter((s) => s.seat_floor === 2 || s.seat_code.startsWith('B'));

  const inspectedCount = seats.filter((s) => s.status === 'DA_DAT' && s.is_picked_up).length;
  const uninspectedCount = seats.filter((s) => s.status === 'DA_DAT' && !s.is_picked_up).length;
  const holdingCount = seats.filter((s) => s.status === 'DANG_GIU').length;
  const availableCount = seats.filter((s) => s.status === 'TRONG').length;

  const renderTile = (s: TripSeatDetail) => {
    if (mode === 'booking') {
      const isSelected = selectedSeats.includes(s.seat_code);
      const isBooked = s.status === 'DA_DAT';
      const isHolding = s.status === 'DANG_GIU';
      const disabled = isBooked || isHolding;

      let tileCls =
        'border-[#FECDD3] bg-[#FFF1F2] text-slate-800 hover:border-[#C8102E] hover:shadow-xs cursor-pointer';
      let label = s.seat_code;

      if (isSelected) {
        tileCls = 'border-[#C8102E] bg-[#C8102E] text-white shadow-sm cursor-pointer';
      } else if (isBooked) {
        tileCls = 'border-[#CBD5E1] bg-[#E2E8F0] text-slate-500 cursor-not-allowed';
        label = `${s.seat_code} ✕`;
      } else if (isHolding) {
        tileCls = 'border-[#FDE047] bg-[#FEF9C3] text-amber-800 cursor-not-allowed';
      }

      return (
        <button
          key={s.id}
          type="button"
          disabled={disabled}
          onClick={() => onToggleSeat?.(s.seat_code)}
          title={
            isBooked
              ? `${s.seat_code} — Đã đặt${s.passenger_name ? ` (${s.passenger_name})` : ''}`
              : isHolding
                ? `${s.seat_code} — Đang giữ tạm`
                : `${s.seat_code} — Ghế trống (${formatCurrency(price)})`
          }
          className={`flex h-12 items-center justify-center rounded-xl border text-xs font-bold transition select-none ${tileCls}`}
        >
          {label}
        </button>
      );
    }

    // Inspect mode (Điều phối / Tài xế / Phụ xe)
    const isInspected = s.status === 'DA_DAT' && Boolean(s.is_picked_up);
    const isUninspected = s.status === 'DA_DAT' && !s.is_picked_up;
    const isHolding = s.status === 'DANG_GIU';

    let tileCls = 'border-[#FECDD3] bg-[#FFF1F2] text-slate-800';
    let label = s.seat_code;

    if (isInspected) {
      tileCls = 'border-[#15803D] bg-[#16A34A] text-white';
      label = `${s.seat_code} ✓`;
    } else if (isUninspected) {
      tileCls = 'border-[#CBD5E1] bg-[#E2E8F0] text-slate-700';
      label = `${s.seat_code} ✕`;
    } else if (isHolding) {
      tileCls = 'border-[#FDE047] bg-[#FEF9C3] text-amber-800';
    }

    return (
      <button
        key={s.id}
        type="button"
        onClick={() => onInspectSeat?.(s)}
        title={
          s.passenger_name
            ? `${s.seat_code}: ${s.passenger_name} (${s.passenger_phone})`
            : `${s.seat_code}: ${s.status}`
        }
        className={`flex h-12 flex-col items-center justify-center rounded-xl border text-xs font-bold transition hover:opacity-90 ${tileCls}`}
      >
        <span>{label}</span>
        {s.passenger_name && (
          <span className="max-w-full truncate px-1 text-[10px] font-medium opacity-90">
            {s.passenger_name.split(' ').slice(-1)[0]}
          </span>
        )}
      </button>
    );
  };

  return (
    <div className="mx-auto w-full max-w-md">
      {/* Legend matching Android screenshot */}
      {mode === 'booking' ? (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2 px-1 text-xs">
          <div className="flex items-center gap-1.5 text-slate-500">
            <span className="h-4 w-4 rounded bg-[#E2E8F0] border border-[#CBD5E1]" />
            <span>Không bán</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-600">
            <span className="h-4 w-4 rounded bg-[#C8102E]" />
            <span>Đang chọn</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-500">
            <span className="h-4 w-4 rounded bg-[#FEF08A] border border-[#FDE047]" />
            <span>Đang giữ</span>
          </div>
          <div className="flex items-center gap-1.5">
            <span className="h-4 w-4 rounded-full bg-[#FFF1F2] border-2 border-[#FECDD3]" />
            <div className="leading-tight">
              <div className="font-bold text-slate-800">Ghế trống</div>
              <div className="font-extrabold text-slate-900">{formatCurrency(price)}</div>
            </div>
          </div>
        </div>
      ) : (
        <div className="mb-4 grid grid-cols-2 gap-2 px-1 text-xs font-semibold">
          <div className="flex items-center gap-1.5 text-emerald-700">
            <span className="h-4 w-4 rounded bg-[#16A34A]" />
            <span>Đã soát ({inspectedCount})</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-600">
            <span className="h-4 w-4 rounded bg-[#E2E8F0] border border-[#CBD5E1]" />
            <span>Chưa soát ({uninspectedCount})</span>
          </div>
          <div className="flex items-center gap-1.5 text-amber-700">
            <span className="h-4 w-4 rounded bg-[#FEF9C3] border border-[#FDE047]" />
            <span>Đang giữ ({holdingCount})</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-800">
            <span className="h-4 w-4 rounded-full bg-[#FFF1F2] border-2 border-[#FECDD3]" />
            <span>Ghế trống ({availableCount})</span>
          </div>
        </div>
      )}

      {/* White rounded bus layout card with A | divider | B */}
      <div className="rounded-[26px] border border-slate-200/90 bg-white p-5 shadow-md shadow-slate-200/60">
        <div className="grid grid-cols-[1fr_1px_1fr] items-start gap-4">
          {/* Left bank A (2 columns) */}
          <div className="grid grid-cols-2 gap-2.5">
            {leftSeats.map(renderTile)}
          </div>

          {/* Center aisle divider */}
          <div className="h-full min-h-[260px] w-px bg-slate-200" />

          {/* Right bank B (2 columns) */}
          <div className="grid grid-cols-2 gap-2.5">
            {rightSeats.map(renderTile)}
          </div>
        </div>
      </div>
    </div>
  );
};
