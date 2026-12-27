import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { DialogProblem } from '@/components/common/DialogProblem'
import { InviteDialog } from '@/components/trip/InviteDialog'
import { PersonFace } from '@/components/trip/PersonFace'
import { TRIP_ROLE_LABELS } from '@/constants/trips'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type { InviteRole, TripDetail, TripMember } from '@/types/trip'

const nameOf = (m: Pick<TripMember, 'displayName'>) => m.displayName ?? 'Thành viên Voyager'

/** Tab Thành viên (FR-007): chủ chuyến đi mời, đổi vai trò, bỏ người và huỷ lời mời;
 *  thành viên khác rời chuyến đi. Máy chủ vẫn kiểm lại mọi quyền. */
export function MemberPanel({
  trip,
  me,
  onMembers,
  onReload,
  onLeft,
}: {
  trip: TripDetail
  /** Mã User đang đăng nhập; trống khi chưa biết. */
  me: string | undefined
  onMembers: (members: TripMember[]) => void
  onReload: () => void
  onLeft: () => void
}) {
  const [problem, setProblem] = useState<string>()
  const [removing, setRemoving] = useState<TripMember>()
  const [leaving, setLeaving] = useState(false)
  const [inviting, setInviting] = useState(false)

  const editable = trip.status !== 'COMPLETED' && trip.status !== 'CANCELLED'
  const manage = trip.myRole === 'OWNER' && editable
  const pending = trip.pendingInvitations ?? []
  const canLeave = trip.myRole !== 'OWNER' && !!me

  async function changeRole(member: TripMember, role: InviteRole) {
    setProblem(undefined)
    try {
      onMembers(await tripService.changeMemberRole(trip.id, member.userId, role))
    } catch {
      setProblem('Chưa đổi được vai trò. Thử lại sau.')
    }
  }

  async function cancel(invitationId: string) {
    setProblem(undefined)
    try {
      await tripService.cancelInvitation(trip.id, invitationId)
    } catch (error) {
      const { status } = error as ApiError
      if (status !== 404 && status !== 409) return setProblem('Chưa huỷ được lời mời. Thử lại sau.')
      setProblem('Lời mời đã được trả lời hoặc đã huỷ.')
    }
    onReload()
  }

  const summary = `${trip.members.length} thành viên${
    pending.length ? ` · ${pending.length} lời mời đang chờ` : ''
  }`

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-ink-2">{summary}</p>
        <div className="flex gap-2">
          {manage && (
            <Button onClick={() => setInviting(true)}>
              <span aria-hidden className="material-symbols-outlined mr-1.5 text-lg">
                person_add
              </span>
              Mời bạn bè
            </Button>
          )}
          {canLeave && (
            <Button variant="outline" onClick={() => setLeaving(true)}>
              Rời chuyến đi
            </Button>
          )}
        </div>
      </div>
      <DialogProblem>{problem}</DialogProblem>

      <ul aria-label="Thành viên" className="divide-y divide-line">
        {trip.members.map((m) => (
          <li key={m.userId} className="flex items-center gap-3 py-2.5">
            <PersonFace name={nameOf(m)} avatarUrl={m.avatarUrl} />
            <span className="min-w-0 flex-1 font-semibold text-ink">
              {nameOf(m)}
              {m.username && <span className="ml-1.5 font-normal text-ink-2">@{m.username}</span>}
            </span>
            {manage && m.role !== 'OWNER' ? (
              <>
                <select
                  aria-label={`Vai trò của ${nameOf(m)}`}
                  value={m.role}
                  onChange={(event) => void changeRole(m, event.target.value as InviteRole)}
                  className="h-9 rounded-full border border-line bg-white px-3 text-sm text-ink"
                >
                  <option value="EDITOR">{TRIP_ROLE_LABELS.EDITOR}</option>
                  <option value="VIEWER">{TRIP_ROLE_LABELS.VIEWER}</option>
                </select>
                <Button
                  variant="ghost"
                  className="h-9 px-3"
                  aria-label={`Bỏ ${nameOf(m)} khỏi chuyến đi`}
                  onClick={() => setRemoving(m)}
                >
                  <span aria-hidden className="material-symbols-outlined text-lg">
                    person_remove
                  </span>
                </Button>
              </>
            ) : (
              <span className="text-sm text-ink-2">{TRIP_ROLE_LABELS[m.role]}</span>
            )}
          </li>
        ))}
      </ul>

      {pending.length > 0 && (
        <div>
          <h3 className="font-display text-sm font-bold text-ink">Lời mời đang chờ</h3>
          <ul aria-label="Lời mời đang chờ" className="mt-1 divide-y divide-line">
            {pending.map((i) => (
              <li key={i.id} className="flex items-center gap-3 py-2.5">
                <PersonFace name={nameOf(i.invitee)} avatarUrl={i.invitee.avatarUrl} />
                <span className="min-w-0 flex-1 text-ink">
                  {nameOf(i.invitee)}
                  <span className="ml-1.5 text-sm text-ink-2">{TRIP_ROLE_LABELS[i.role]}</span>
                </span>
                {manage && (
                  <Button
                    variant="ghost"
                    className="h-8 px-3 text-sm"
                    aria-label={`Huỷ lời mời gửi ${nameOf(i.invitee)}`}
                    onClick={() => void cancel(i.id)}
                  >
                    Huỷ lời mời
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}

      {inviting && (
        <InviteDialog
          tripId={trip.id}
          onClose={() => setInviting(false)}
          onInvited={() => {
            setInviting(false)
            onReload()
          }}
        />
      )}
      {removing && (
        <ConfirmDialog
          title="Bỏ thành viên?"
          action="Bỏ khỏi chuyến đi"
          failed="Chưa bỏ được thành viên. Thử lại sau."
          run={() => tripService.removeMember(trip.id, removing.userId)}
          onClose={() => setRemoving(undefined)}
          onDone={() => {
            setRemoving(undefined)
            onReload()
          }}
        >
          {nameOf(removing)} sẽ không xem hay sửa được chuyến đi này nữa.
        </ConfirmDialog>
      )}
      {leaving && me && (
        <ConfirmDialog
          title="Rời chuyến đi?"
          action="Rời chuyến đi"
          failed="Chưa rời được chuyến đi. Thử lại sau."
          run={() => tripService.removeMember(trip.id, me)}
          onClose={() => setLeaving(false)}
          onDone={onLeft}
        >
          Bạn sẽ không xem được chuyến đi này nữa, trừ khi được mời lại.
        </ConfirmDialog>
      )}
    </div>
  )
}
