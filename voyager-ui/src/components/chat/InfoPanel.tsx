import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { Fold } from '@/components/chat/Fold'
import { AddPeopleDialog, RenameDialog } from '@/components/chat/GroupDialogs'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { SentPictures } from '@/components/chat/SentPictures'
import { Button } from '@/components/common/Button'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { publicProfilePath } from '@/constants/paths'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import { messageService } from '@/services/messageService'
import type { ChatMember, Conversation } from '@/types/api'
import { isolate, personName } from '@/utils/chat'
import { cn } from '@/utils/cn'

function Member({
  member,
  mine,
  onRemove,
}: {
  member: ChatMember
  mine: boolean
  /** Chỉ quản trị viên nhóm có, trên người khác. */
  onRemove?: () => void
}) {
  const avatar = <ChatAvatar person={member} size={10} />
  const face = (
    <>
      {/* Presence chỉ biết bạn bè, nên chấm chỉ hiện ở bạn bè. */}
      {!mine ? <OnlineBadge userId={member.userId}>{avatar}</OnlineBadge> : avatar}
      <span className="min-w-0 wrap-anywhere">
        <bdi className="font-semibold">{personName(member)}</bdi>
        {mine && <span className="text-ink-2"> (bạn)</span>}
        {member.role === 'ADMIN' && (
          <span className="block text-xs text-ink-2">Quản trị viên nhóm</span>
        )}
      </span>
    </>
  )
  const style = 'flex min-w-0 flex-1 items-center gap-3 rounded-2xl p-2'
  return (
    <li className="flex items-center gap-1">
      {member.username ? (
        <Link to={publicProfilePath(member.username)} className={cn(style, 'hover:bg-canvas')}>
          {face}
        </Link>
      ) : (
        <span className={style}>{face}</span>
      )}
      {onRemove && (
        <button
          type="button"
          aria-label={`Xoá ${personName(member)} khỏi nhóm`}
          title="Xoá khỏi nhóm"
          onClick={onRemove}
          className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-danger-c hover:text-danger focus-visible:shadow-focus focus-visible:outline-none"
        >
          <span aria-hidden className="material-symbols-outlined">
            person_remove
          </span>
        </button>
      )}
    </li>
  )
}

type GroupAction = 'add' | 'rename' | 'leave' | { remove: ChatMember }

/** Nút tròn có chữ nhỏ bên dưới, hàng việc dưới tên. */
const ACTION =
  'group flex max-w-24 min-w-0 flex-1 cursor-pointer flex-col items-center gap-1 rounded-2xl p-1 text-center text-xs focus-visible:shadow-focus focus-visible:outline-none'
const CIRCLE = 'grid size-10 place-items-center rounded-full bg-canvas group-hover:bg-line'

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
    <>
      <button
        type="button"
        role="switch"
        aria-checked={muted}
        aria-disabled={busy}
        title={muted ? 'Bật lại thông báo' : undefined}
        onClick={() => void toggle()}
        className={ACTION}
      >
        <span aria-hidden className={cn(CIRCLE, muted && 'bg-primary! text-white')}>
          <span className="material-symbols-outlined">
            {muted ? 'notifications_off' : 'notifications'}
          </span>
        </span>
        Tắt thông báo
      </button>
      {failed && (
        <p role="alert" className="order-last w-full text-center text-sm text-danger">
          Chưa đổi được. Vui lòng thử lại.
        </p>
      )}
    </>
  )
}

/** Màn rộng: cột bên phải luôn hiện. Hẹp hơn: phủ lên khung chat khi `open`. */
export function InfoPanel({
  conversation,
  myId,
  open,
  onClose,
  onJump,
  onSearch,
  onChanged,
  onLeaving,
  onLeft,
}: {
  conversation: Conversation
  myId: string
  open: boolean
  onClose: () => void
  onJump: (seq: number) => void
  onSearch: () => void
  /** Thành viên hay tên nhóm vừa đổi; không kèm bản mới thì hỏi lại. */
  onChanged: (found?: Conversation) => void
  /** Sắp xin rời (`true`), hoặc lần xin vừa hỏng: 404 tới trước câu trả lời vẫn là tự rời. */
  onLeaving: (leaving: boolean) => void
  onLeft: () => void
}) {
  const { id: conversationId, members } = conversation
  const close = useRef<HTMLButtonElement>(null)
  const box = useRef<HTMLElement>(null)
  const group = conversation.kind === 'GROUP'
  const admin = group && members.some((it) => it.userId === myId && it.role === 'ADMIN')
  const [acting, setActing] = useState<GroupAction>()
  const done = () => setActing(undefined)

  // Nút "Xoá" vừa dùng sắp mất cùng dòng của nó: tiêu điểm về bảng, sau khi hộp thoại đã đóng.
  const [removedOne, setRemovedOne] = useState(0)
  useLayoutEffect(() => {
    if (removedOne) box.current?.focus()
  }, [removedOne])

  const leave = async () => {
    onLeaving(true)
    try {
      await messageService.removeMember(conversationId, myId)
    } catch (error) {
      if ((error as { status: number }).status !== 404) onLeaving(false)
      throw error
    }
  }
  const heir = members.find((it) => it.userId !== myId)
  const other = group ? undefined : heir
  const name = group ? (conversation.name ?? 'Nhóm') : personName(other)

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
    <>
      <aside
        ref={box}
        id="chat-info"
        tabIndex={-1}
        aria-label="Thông tin"
        className={cn(
          'min-h-0 overflow-y-auto bg-white p-4 shadow-card md:rounded-3xl',
          'max-[85rem]:col-start-1 max-[85rem]:row-start-1 max-[85rem]:z-10',
          !open && 'max-[85rem]:hidden',
        )}
      >
        {/* Chỉ bản phủ mới đóng được. */}
        <div className="flex justify-end min-[85rem]:hidden">
          <button
            ref={close}
            type="button"
            aria-label="Đóng thông tin"
            onClick={onClose}
            className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-full hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
          >
            <span aria-hidden className="material-symbols-outlined">
              close
            </span>
          </button>
        </div>
        <div className="flex flex-col items-center gap-1 text-center">
          {group ? (
            <GroupAvatar people={members.filter((it) => it.userId !== myId)} size={20} />
          ) : (
            <ChatAvatar person={other} size={20} />
          )}
          <p className="mt-1 max-w-full font-display text-lg font-bold wrap-anywhere">
            <bdi>{name}</bdi>
          </p>
          <p className="max-w-full text-sm wrap-anywhere text-ink-2">
            {group ? 'Nhóm chat' : other?.username && `@${other.username}`}
          </p>
        </div>
        <div className="mt-3 flex flex-wrap items-start justify-center gap-2">
          {other?.username && (
            <Link to={publicProfilePath(other.username)} className={ACTION}>
              <span aria-hidden className={CIRCLE}>
                <span className="material-symbols-outlined">person</span>
              </span>
              Trang cá nhân
            </Link>
          )}
          <MuteSwitch conversationId={conversationId} />
          <button type="button" onClick={onSearch} className={ACTION}>
            <span aria-hidden className={CIRCLE}>
              <span className="material-symbols-outlined">search</span>
            </span>
            Tìm trong cuộc trò chuyện
          </button>
        </div>
        {group && (
          <div className="mt-4">
            <Fold title="Thành viên">
              <ul className="space-y-1">
                {members.map((member) => (
                  <Member
                    key={member.userId}
                    member={member}
                    mine={member.userId === myId}
                    onRemove={
                      admin && member.userId !== myId
                        ? () => setActing({ remove: member })
                        : undefined
                    }
                  />
                ))}
              </ul>
            </Fold>
            <div className="mt-2 flex flex-wrap gap-2">
              <Button variant="soft" onClick={() => setActing('add')}>
                Thêm người
              </Button>
              {admin && (
                <Button variant="soft" onClick={() => setActing('rename')}>
                  Đổi tên
                </Button>
              )}
              <Button variant="outline" className="text-danger" onClick={() => setActing('leave')}>
                Rời nhóm
              </Button>
            </div>
          </div>
        )}
        <SentPictures
          conversationId={conversationId}
          myId={myId}
          members={members}
          onJump={onJump}
        />
      </aside>
      {acting === 'add' && (
        <AddPeopleDialog
          conversationId={conversationId}
          memberIds={members.map((it) => it.userId)}
          onClose={done}
          onAdded={onChanged}
          onStale={() => onChanged()}
        />
      )}
      {acting === 'rename' && (
        <RenameDialog
          conversationId={conversationId}
          name={conversation.name ?? ''}
          version={conversation.version}
          onClose={done}
          onRenamed={onChanged}
          onStale={onChanged}
        />
      )}
      {acting === 'leave' && (
        <ConfirmDialog
          forbidden="Bạn không còn là quản trị viên nhóm."
          title="Rời nhóm?"
          action="Rời nhóm"
          run={leave}
          onClose={done}
          onDone={onLeft}
        >
          {members.length === 1
            ? 'Bạn là người cuối cùng: nhóm, tin nhắn và ảnh của nhóm sẽ bị xoá.'
            : 'Bạn sẽ không đọc được tin nhắn của nhóm nữa.'}
          {admin && heir && ` ${isolate(personName(heir))} sẽ là quản trị viên nhóm mới.`}
        </ConfirmDialog>
      )}
      {typeof acting === 'object' && (
        <ConfirmDialog
          forbidden="Bạn không còn là quản trị viên nhóm."
          title={`Xoá ${isolate(personName(acting.remove))} khỏi nhóm?`}
          action="Xoá khỏi nhóm"
          run={() => messageService.removeMember(conversationId, acting.remove.userId)}
          onClose={done}
          onDone={() => {
            done()
            onChanged()
            setRemovedOne((it) => it + 1)
          }}
        >
          Người này sẽ không đọc được tin nhắn của nhóm nữa.
        </ConfirmDialog>
      )}
    </>
  )
}
