import type { ReactNode } from 'react'

/** Một mục gập mở của cột thông tin, mở sẵn. */
export function Fold({ title, children }: { title: string; children: ReactNode }) {
  return (
    <details open className="group/fold">
      <summary className="flex cursor-pointer list-none items-center justify-between gap-2 rounded-2xl p-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none [&::-webkit-details-marker]:hidden">
        <h2 className="min-w-0 font-display font-bold">{title}</h2>
        <span
          aria-hidden
          className="material-symbols-outlined shrink-0 text-ink-2 group-open/fold:rotate-180"
        >
          expand_more
        </span>
      </summary>
      <div className="pt-1">{children}</div>
    </details>
  )
}
