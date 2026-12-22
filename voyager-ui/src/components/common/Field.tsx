import type { ReactNode } from 'react'

export const inputClass =
  'mt-1 w-full rounded-lg border border-line bg-white px-3 py-2 text-sm text-ink focus:border-primary focus:outline-none focus:ring-1 focus:ring-primary'

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="block text-xs font-semibold text-ink-2">
      {label}
      {children}
    </label>
  )
}
