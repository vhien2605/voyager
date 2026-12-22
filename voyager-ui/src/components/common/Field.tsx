import type { ReactNode } from 'react'

export const inputClass =
  'mt-1.5 w-full rounded-2xl border border-line bg-white px-4 py-2.5 text-sm font-normal text-ink transition outline-none focus:border-primary focus:shadow-focus'

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="block text-xs font-semibold text-ink-2">
      {label}
      {children}
    </label>
  )
}
