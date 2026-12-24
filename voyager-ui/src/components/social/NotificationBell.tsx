import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { CountBadge } from '@/components/social/CountBadge'
import { NotificationList } from '@/components/social/NotificationList'
import { PATHS } from '@/constants/paths'
import { useNotifications } from '@/hooks/useNotifications'
import { unreadLabel } from '@/utils/unreadLabel'

/** Chuông ở góc phải trên màn rộng, bấm thì thả bảng xuống. */
export function NotificationBell() {
  const { unread } = useNotifications()
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])

  return (
    <div
      ref={root}
      className="relative max-md:hidden"
      onKeyDown={({ key }) => {
        if (key !== 'Escape' || !open) return
        setOpen(false)
        trigger.current?.focus()
      }}
    >
      <button
        ref={trigger}
        type="button"
        aria-label={unreadLabel(unread)}
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="grid size-10 place-items-center rounded-full bg-canvas hover:bg-line focus-visible:shadow-focus"
      >
        <span aria-hidden className="relative flex">
          <span className="material-symbols-outlined">notifications</span>
          <CountBadge count={unread} />
        </span>
      </button>
      {open && (
        <div className="absolute top-full right-0 z-50 mt-2 max-h-[calc(100svh-6rem)] w-90 overflow-y-auto rounded-3xl border border-line bg-white p-3 shadow-card">
          <NotificationList onOpen={() => setOpen(false)} />
          <Link
            to={PATHS.notifications}
            onClick={() => setOpen(false)}
            className="mt-2 block rounded-full py-2 text-center text-sm font-semibold text-primary hover:bg-canvas"
          >
            Xem tất cả thông báo
          </Link>
        </div>
      )}
    </div>
  )
}
