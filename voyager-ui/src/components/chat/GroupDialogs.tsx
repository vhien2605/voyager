import { useState, type FormEvent, type ReactNode } from 'react'
import { NAME_RULE } from '@/components/chat/NewGroupDialog'
import { PeoplePicker } from '@/components/chat/PeoplePicker'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { Field, inputClass } from '@/components/common/Field'
import { messageService } from '@/services/messageService'
import type { ApiError, Conversation, Person } from '@/types/api'
import { checkName, isolate } from '@/utils/chat'

/** Nhiều nhất chừng này người trong một nhóm. */
const GROUP_SIZE = 50

function Buttons({
  busy,
  off,
  label,
  onClose,
  onConfirm,
  safe,
}: {
  busy: boolean
  off?: boolean
  label: string
  onClose: () => void
  /** Không có thì nút gửi biểu mẫu. */
  onConfirm?: () => void
  /** Huỷ nhận tiêu điểm đầu tiên. */
  safe?: boolean
}) {
  return (
    <div className="mt-4 flex justify-end gap-2">
      <Button
        data-safe={safe || undefined}
        variant="ghost"
        aria-disabled={busy}
        onClick={() => !busy && onClose()}
      >
        Huỷ
      </Button>
      <Button
        type={onConfirm ? 'button' : 'submit'}
        aria-disabled={busy || off}
        onClick={onConfirm}
      >
        {label}
      </Button>
    </div>
  )
}

function Problem({ children }: { children?: string }) {
  if (!children) return null
  return (
    <p role="alert" className="mt-2 text-sm text-danger">
      {children}
    </p>
  )
}

export function AddPeopleDialog({
  conversationId,
  memberIds,
  onClose,
  onAdded,
  onStale,
}: {
  conversationId: string
  memberIds: string[]
  onClose: () => void
  onAdded: (found: Conversation) => void
  /** Máy chủ biết thành viên khác với đây. */
  onStale: () => void
}) {
  const [selected, setSelected] = useState<Person[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const room = Math.max(0, GROUP_SIZE - memberIds.length)

  const add = async (event: FormEvent) => {
    event.preventDefault()
    if (!selected.length || busy) return
    setBusy(true)
    setError(undefined)
    try {
      onAdded(
        await messageService.addMembers(
          conversationId,
          selected.map((it) => it.userId),
        ),
      )
      onClose()
    } catch (failure) {
      const { code, userIds = [] } = failure as ApiError
      const names = selected
        .filter((it) => userIds.includes(it.userId))
        .map((it) => isolate(it.displayName))
        .join(', ')
      if (code === 'ALREADY_MEMBER' || code === 'GROUP_FULL') onStale()
      setError(
        code === 'NOT_MESSAGEABLE' && names
          ? `${names} không còn là bạn bè của bạn. Bỏ họ khỏi danh sách rồi thử lại.`
          : code === 'ALREADY_MEMBER' && names
            ? `${names} đã ở trong nhóm.`
            : code === 'GROUP_FULL'
              ? `Nhóm không còn đủ chỗ. Nhóm có tối đa ${GROUP_SIZE} người.`
              : 'Chưa thêm được. Vui lòng thử lại.',
      )
      setBusy(false)
    }
  }

  return (
    <Dialog title="Thêm người" busy={busy} onClose={onClose}>
      <form onSubmit={(event) => void add(event)}>
        {room === 0 && <p className="mt-2 text-sm text-ink-2">Nhóm đã đủ {GROUP_SIZE} người.</p>}
        <PeoplePicker
          exclude={new Set(memberIds)}
          selected={selected}
          onChange={setSelected}
          max={room}
        />
        <p className="mt-3 rounded-2xl bg-pc p-3 text-sm">
          Người mới sẽ đọc được toàn bộ tin nhắn cũ của nhóm.
        </p>
        <Problem>{error}</Problem>
        <Buttons busy={busy} off={!selected.length} label="Thêm" onClose={onClose} />
      </form>
    </Dialog>
  )
}

export function RenameDialog({
  conversationId,
  name,
  version,
  onClose,
  onRenamed,
  onStale,
}: {
  conversationId: string
  name: string
  version: number
  onClose: () => void
  onRenamed: (found: Conversation) => void
  onStale: (found: Conversation) => void
}) {
  const [typed, setTyped] = useState(name)
  // Giữ phiên bản lúc mở: tên đổi trong lúc đang gõ phải được báo, không bị đè lặng lẽ.
  const [seen, setSeen] = useState(version)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const checked = checkName(typed)

  const save = async (event: FormEvent) => {
    event.preventDefault()
    if (!checked.valid || busy) return
    setBusy(true)
    setError(undefined)
    try {
      onRenamed(await messageService.rename(conversationId, checked.name, seen))
      onClose()
    } catch (failure) {
      let words = 'Chưa đổi được tên. Vui lòng thử lại.'
      if ((failure as ApiError).code === 'VERSION_CONFLICT') {
        const found = await messageService.getConversation(conversationId).catch(() => undefined)
        if (found) {
          setSeen(found.version)
          onStale(found)
          words = `Có người vừa đổi tên nhóm thành “${isolate(found.name ?? '')}”. Bấm Lưu lần nữa nếu bạn vẫn muốn đổi.`
        }
      }
      setError(words)
      setBusy(false)
    }
  }

  return (
    <Dialog title="Đổi tên nhóm" busy={busy} onClose={onClose}>
      <form onSubmit={(event) => void save(event)} className="mt-3">
        <Field label="Tên nhóm">
          <input
            data-safe
            value={typed}
            onChange={(event) => setTyped(event.target.value)}
            className={inputClass}
          />
        </Field>
        {!checked.valid && <p className="mt-1 text-xs text-danger">{NAME_RULE}</p>}
        <Problem>{error}</Problem>
        <Buttons busy={busy} off={!checked.valid} label="Lưu" onClose={onClose} />
      </form>
    </Dialog>
  )
}

/** Hỏi lại trước khi rời nhóm hay xoá người. */
export function ConfirmDialog({
  title,
  action,
  run,
  onClose,
  onDone,
  children,
}: {
  title: string
  action: string
  run: () => Promise<void>
  onClose: () => void
  onDone: () => void
  children: ReactNode
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()

  const confirm = async () => {
    if (busy) return
    setBusy(true)
    setError(undefined)
    try {
      await run()
    } catch (failure) {
      const { status } = failure as ApiError
      // 404: mình hay người kia không còn trong nhóm, việc muốn làm đã xong.
      if (status !== 404) {
        setError(
          status === 403
            ? 'Bạn không còn là quản trị viên nhóm.'
            : 'Chưa làm được. Vui lòng thử lại.',
        )
        return setBusy(false)
      }
    }
    onDone()
  }

  return (
    <Dialog title={title} busy={busy} onClose={onClose}>
      <p className="mt-2 text-sm text-ink-2">{children}</p>
      <Problem>{error}</Problem>
      <Buttons safe busy={busy} label={action} onClose={onClose} onConfirm={() => void confirm()} />
    </Dialog>
  )
}
