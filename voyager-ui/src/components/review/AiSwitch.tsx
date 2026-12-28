/** Lựa chọn cho AI đọc một đánh giá (D23). */
export function AiSwitch({
  checked,
  onChange,
}: {
  checked: boolean
  onChange: (checked: boolean) => void
}) {
  return (
    <label className="flex cursor-pointer items-center justify-between gap-4 rounded-2xl border border-line px-4 py-3 has-checked:border-primary has-checked:bg-pc">
      <span className="min-w-0">
        <span className="block text-sm font-semibold">Cho phép AI đọc</span>
        <span className="block text-xs text-ink-2">
          AI của Voyager có thể đọc đánh giá này để gợi ý cho người khác, không kèm tên bạn.
        </span>
      </span>
      <input
        type="checkbox"
        role="switch"
        className="size-5 shrink-0 accent-primary"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
      />
    </label>
  )
}
