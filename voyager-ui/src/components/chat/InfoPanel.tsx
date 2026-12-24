import { useEffect, useRef } from 'react'
import { Link } from 'react-router'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { publicProfilePath } from '@/constants/paths'
import type { ChatMember } from '@/types/api'
import { personName } from '@/utils/chat'
import { cn } from '@/utils/cn'

function Member({ member, mine }: { member: ChatMember; mine: boolean }) {
  const face = (
    <>
      <ChatAvatar person={member} size={10} />
      <span className="min-w-0 wrap-anywhere">
        <bdi className="font-semibold">{personName(member)}</bdi>
        {mine && <span className="text-ink-2"> (bạn)</span>}
      </span>
    </>
  )
  const style = 'flex items-center gap-3 rounded-2xl p-2'
  return (
    <li>
      {member.username ? (
        <Link to={publicProfilePath(member.username)} className={cn(style, 'hover:bg-canvas')}>
          {face}
        </Link>
      ) : (
        <span className={style}>{face}</span>
      )}
    </li>
  )
}

/** Màn rộng: cột bên phải luôn hiện. Hẹp hơn: phủ lên khung chat khi `open`. */
export function InfoPanel({
  myId,
  members,
  open,
  onClose,
}: {
  myId: string
  members: ChatMember[]
  open: boolean
  onClose: () => void
}) {
  const close = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!open) return
    close.current?.focus()
    const esc = (event: KeyboardEvent) => event.key === 'Escape' && onClose()
    document.addEventListener('keydown', esc)
    return () => document.removeEventListener('keydown', esc)
  }, [open, onClose])

  return (
    <aside
      id="chat-info"
      aria-label="Thông tin"
      className={cn(
        'min-h-0 overflow-y-auto bg-white p-4 shadow-card md:rounded-3xl',
        'max-[85rem]:col-start-1 max-[85rem]:row-start-1 max-[85rem]:z-10',
        !open && 'max-[85rem]:hidden',
      )}
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-display text-lg font-bold">Thành viên</h2>
        <button
          ref={close}
          type="button"
          aria-label="Đóng thông tin"
          onClick={onClose}
          className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none min-[85rem]:hidden"
        >
          <span aria-hidden className="material-symbols-outlined">
            close
          </span>
        </button>
      </div>
      <ul className="mt-3 space-y-1">
        {members.map((member) => (
          <Member key={member.userId} member={member} mine={member.userId === myId} />
        ))}
      </ul>
    </aside>
  )
}
