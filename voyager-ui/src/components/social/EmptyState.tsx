import type { ReactNode } from 'react'

export function EmptyState({
  icon,
  title,
  children,
}: {
  icon: string
  title: string
  children: ReactNode
}) {
  return (
    <div className="mx-auto w-full max-w-208 rounded-3xl bg-white px-6 py-12 text-center shadow-card">
      <span
        aria-hidden
        className="mx-auto grid size-16 place-items-center rounded-full bg-pc text-primary"
      >
        <span className="material-symbols-outlined">{icon}</span>
      </span>
      <p className="mt-3 font-display text-lg font-bold">{title}</p>
      {/* Đoạn chữ đứng riêng một dòng; nút và liên kết xếp hàng, tự xuống dòng. */}
      <div className="mt-2 flex flex-wrap items-center justify-center gap-x-4 gap-y-2 text-ink-2 [&>p]:basis-full">
        {children}
      </div>
    </div>
  )
}
