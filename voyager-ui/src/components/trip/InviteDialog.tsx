import { useEffect, useState } from 'react'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { DialogProblem } from '@/components/common/DialogProblem'
import { PersonFace } from '@/components/trip/PersonFace'
import { TRIP_ROLE_LABELS } from '@/constants/trips'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type { InvitablePerson, InviteRole } from '@/types/trip'

/** Một lần mời tối đa 20 người (FR-007). */
const MAX_PICKED = 20
const ROLES: InviteRole[] = ['EDITOR', 'VIEWER']

const PROBLEMS: Record<string, string> = {
  LIMIT_EXCEEDED: 'Chuyến đi đã đủ 20 người (tính cả lời mời đang chờ).',
  NOT_INVITABLE:
    'Có người không mời được nữa: không còn là bạn bè hoặc đã chặn nhau. Hãy mở lại danh sách.',
  ALREADY_MEMBER: 'Có người đã ở trong chuyến đi.',
  TRIP_READ_ONLY: 'Chuyến đi đã kết thúc hoặc đã huỷ nên không mời thêm được.',
}

const nameOf = (p: InvitablePerson) =>
  p.displayName ?? (p.username ? `@${p.username}` : 'Bạn bè Voyager')

/** Chọn bạn bè (Friendship) chưa ở trong chuyến đi và gửi lời mời với một vai trò. */
export function InviteDialog({
  tripId,
  onClose,
  onInvited,
}: {
  tripId: string
  onClose: () => void
  onInvited: () => void
}) {
  const [friends, setFriends] = useState<InvitablePerson[]>()
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [role, setRole] = useState<InviteRole>('EDITOR')
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string>()

  useEffect(() => {
    let live = true
    tripService.invitableFriends(tripId).then(
      (list) => live && setFriends(list),
      () => live && setProblem('Chưa tải được danh sách bạn bè. Thử lại sau.'),
    )
    return () => {
      live = false
    }
  }, [tripId])

  const toggle = (userId: string) =>
    setPicked((current) => {
      const next = new Set(current)
      if (next.has(userId)) next.delete(userId)
      else next.add(userId)
      return next
    })

  async function send() {
    setBusy(true)
    setProblem(undefined)
    try {
      const userIds = (friends ?? []).filter((f) => picked.has(f.userId)).map((f) => f.userId)
      await tripService.invite(tripId, userIds, role)
      onInvited()
    } catch (error) {
      const { code } = error as ApiError
      setProblem(PROBLEMS[code ?? ''] ?? 'Chưa gửi được lời mời. Thử lại sau.')
      setBusy(false)
    }
  }

  return (
    <Dialog title="Mời bạn bè" busy={busy} onClose={onClose}>
      {friends === undefined && !problem && <p className="mt-3 text-sm text-ink-2">Đang tải…</p>}
      {friends?.length === 0 && (
        <p className="mt-3 text-sm text-ink-2">Không còn bạn bè nào để mời.</p>
      )}
      {friends && friends.length > 0 && (
        <>
          <ul className="mt-3 max-h-72 divide-y divide-line overflow-y-auto">
            {friends.map((f) => {
              const checked = picked.has(f.userId)
              return (
                <li key={f.userId}>
                  <label className="flex cursor-pointer items-center gap-3 py-2">
                    <input
                      type="checkbox"
                      checked={checked}
                      disabled={!checked && picked.size >= MAX_PICKED}
                      onChange={() => toggle(f.userId)}
                      className="size-4 accent-primary"
                    />
                    <PersonFace name={nameOf(f)} avatarUrl={f.avatarUrl} />
                    <span className="font-semibold text-ink">{nameOf(f)}</span>
                    {f.displayName && f.username && (
                      <span className="text-sm text-ink-2">@{f.username}</span>
                    )}
                  </label>
                </li>
              )
            })}
          </ul>
          <fieldset className="mt-3">
            <legend className="text-sm font-semibold text-ink">Vai trò</legend>
            <div className="mt-1 flex gap-4">
              {ROLES.map((r) => (
                <label key={r} className="flex items-center gap-1.5 text-sm text-ink">
                  <input
                    type="radio"
                    name="invite-role"
                    checked={role === r}
                    onChange={() => setRole(r)}
                    className="accent-primary"
                  />
                  {TRIP_ROLE_LABELS[r]}
                </label>
              ))}
            </div>
          </fieldset>
        </>
      )}
      <DialogProblem>{problem}</DialogProblem>
      <div className="mt-4 flex justify-end gap-2">
        <Button data-safe variant="ghost" aria-disabled={busy} onClick={() => !busy && onClose()}>
          Đóng
        </Button>
        {friends && friends.length > 0 && (
          <Button disabled={busy || picked.size === 0} onClick={() => void send()}>
            Gửi lời mời
          </Button>
        )}
      </div>
    </Dialog>
  )
}
