/** Dòng ghi công "© OpenStreetMap contributors", luôn hiển thị, không cần thao tác. */
export function OsmAttribution({ className = '' }: { className?: string }) {
  return (
    <p className={`text-xs text-ink-2 ${className}`}>
      Dữ liệu bản đồ{' '}
      <a
        href="https://www.openstreetmap.org/copyright"
        target="_blank"
        rel="noopener noreferrer"
        className="underline"
      >
        © OpenStreetMap contributors
      </a>
    </p>
  )
}
