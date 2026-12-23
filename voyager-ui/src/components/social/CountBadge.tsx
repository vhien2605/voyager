/** Số nhỏ màu đỏ đè lên góc biểu tượng; nơi gọi đặt vị trí relative và nhãn đọc được. */
export function CountBadge({ count }: { count: number }) {
  if (count === 0) return null
  return (
    <span
      aria-hidden
      className="absolute -top-2 left-1/2 min-w-5 rounded-full bg-danger px-1 text-center font-sans text-xs leading-5 font-bold text-white"
    >
      {count > 99 ? '99+' : count}
    </span>
  )
}
