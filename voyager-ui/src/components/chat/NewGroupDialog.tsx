import { useRef, useState, type FormEvent } from 'react'
import { PeoplePicker } from '@/components/chat/PeoplePicker'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { Field, inputClass } from '@/components/common/Field'
import { messageService } from '@/services/messageService'
import type { ApiError, Conversation, Person } from '@/types/api'
import { checkName, isolate } from '@/utils/chat'

/** Nhóm từ 3 đến 50 người tính cả người lập. */
const LEAST = 2
const MOST = 49

export const NAME_RULE = 'Tên nhóm cần 1 đến 50 ký tự nhìn thấy được.'

export function NewGroupDialog({
  onClose,
  onCreated,
}: {
  onClose: () => void
  onCreated: (found: Conversation) => void
}) {
  const [name, setName] = useState('')
  const [selected, setSelected] = useState<Person[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  // Một mã cho một (tên, những người): thử lại dùng mã cũ để không lập hai nhóm.
  const request = useRef<{ key: string; id: string }>(undefined)
  const checked = checkName(name)
  const valid = checked.valid && selected.length >= LEAST

  const create = async (event: FormEvent) => {
    event.preventDefault()
    if (!valid || busy) return
    const memberIds = selected.map((it) => it.userId)
    const key = JSON.stringify([checked.name, memberIds.toSorted()])
    if (request.current?.key !== key) request.current = { key, id: crypto.randomUUID() }
    setBusy(true)
    setError(undefined)
    try {
      onCreated(await messageService.createGroup(request.current.id, checked.name, memberIds))
    } catch (failure) {
      const { status, code, userIds = [] } = failure as ApiError
      const names = selected
        .filter((it) => userIds.includes(it.userId))
        .map((it) => isolate(it.displayName))
      // Nhóm của mã này đã lập mà mình không còn ở trong: lần sau là một nhóm mới.
      if (status === 404) request.current = undefined
      setError(
        code === 'NOT_MESSAGEABLE' && names.length
          ? `${names.join(', ')} không còn là bạn bè của bạn. Bỏ họ khỏi danh sách rồi thử lại.`
          : 'Chưa tạo được nhóm. Vui lòng thử lại.',
      )
      setBusy(false)
    }
  }

  return (
    <Dialog title="Tạo nhóm" busy={busy} onClose={onClose}>
      <form onSubmit={(event) => void create(event)} className="mt-3">
        <Field label="Tên nhóm">
          <input
            data-safe
            value={name}
            onChange={(event) => setName(event.target.value)}
            className={inputClass}
          />
        </Field>
        {name && !checked.valid && <p className="mt-1 text-xs text-danger">{NAME_RULE}</p>}
        <PeoplePicker selected={selected} onChange={setSelected} max={MOST} />
        {error && (
          <p role="alert" className="mt-2 text-sm text-danger">
            {error}
          </p>
        )}
        <div className="mt-4 flex justify-end gap-2">
          <Button variant="ghost" aria-disabled={busy} onClick={() => !busy && onClose()}>
            Huỷ
          </Button>
          <Button type="submit" aria-disabled={!valid || busy}>
            Tạo nhóm
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
