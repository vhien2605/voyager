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
    <div className="mx-auto max-w-md rounded-3xl bg-white p-8 text-center shadow-card">
      <span
        aria-hidden
        className="mx-auto grid size-16 place-items-center rounded-full bg-pc text-primary"
      >
        <span className="material-symbols-outlined">{icon}</span>
      </span>
      <p className="mt-3 font-display text-lg font-bold">{title}</p>
      <div className="mt-1 text-ink-2">{children}</div>
    </div>
  )
}
