import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import { SentPictures } from '@/components/chat/SentPictures'
import { publicProfilePath } from '@/constants/paths'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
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

function MuteSwitch({ conversationId }: { conversationId: string }) {
  const store = useChatStore()
  const muted = useChatSelector((it) => it.muted(conversationId))
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  const toggle = async () => {
    if (busy) return
    setBusy(true)
    setFailed(false)
    await store.setMuted(conversationId, !muted).catch(() => setFailed(true))
    setBusy(false)
  }

  return (
    <div className="mt-4 border-t border-line pt-3">
      <button
        type="button"
        role="switch"
        aria-checked={muted}
        aria-disabled={busy}
        onClick={() => void toggle()}
        className="group flex w-full cursor-pointer items-center gap-3 rounded-2xl p-2 text-left font-semibold hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
      >
        <span aria-hidden className="material-symbols-outlined shrink-0 text-ink-2">
          notifications_off
        </span>
        <span className="min-w-0 flex-1">Tắt thông báo</span>
        <span
          aria-hidden
          className="flex h-6 w-11 shrink-0 rounded-full bg-ink-2 p-0.5 group-aria-checked:justify-end group-aria-checked:bg-primary"
        >
          <span className="size-5 rounded-full bg-white" />
        </span>
      </button>
      {failed && (
        <p role="alert" className="mt-1 px-2 text-sm text-danger">
          Chưa đổi được. Vui lòng thử lại.
        </p>
      )}
    </div>
  )
}

/** Màn rộng: cột bên phải luôn hiện. Hẹp hơn: phủ lên khung chat khi `open`. */
export function InfoPanel({
  conversationId,
  myId,
  members,
  open,
  onClose,
  onJump,
}: {
  conversationId: string
  myId: string
  members: ChatMember[]
  open: boolean
  onClose: () => void
  onJump: (seq: number) => void
}) {
  const close = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!open) return
    close.current?.focus()
    // Esc trong hộp xem ảnh chỉ đóng hộp đó.
    const esc = (event: KeyboardEvent) =>
      event.key === 'Escape' && !(event.target as Element).closest?.('dialog') && onClose()
    document.addEventListener('keydown', esc)
    return () => document.removeEventListener('keydown', esc)
  }, [open, onClose])

  return (
    <aside
      id="chat-info"
      tabIndex={-1}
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
      <MuteSwitch conversationId={conversationId} />
      <SentPictures conversationId={conversationId} myId={myId} members={members} onJump={onJump} />
    </aside>
  )
}
