import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '@/components/common/Button'
import { DialogProblem } from '@/components/common/DialogProblem'
import { PersonFace } from '@/components/trip/PersonFace'
import { tripPath } from '@/constants/paths'
import { TRIP_ROLE_LABELS } from '@/constants/trips'
import { tripService } from '@/services/tripService'
import type { ApiError } from '@/types/api'
import type { InvitationForMe } from '@/types/trip'

/** Lời mời tham gia chuyến đi gửi tới mình. Không có lời mời, hay không tải được, thì ẩn. */
export function TripInvitations() {
  const navigate = useNavigate()
  const [items, setItems] = useState<InvitationForMe[]>([])
  const [problem, setProblem] = useState<string>()
  const [busy, setBusy] = useState<string>()

  useEffect(() => {
    let live = true
    tripService.myInvitations().then(
      (list) => live && setItems(list),
      () => undefined,
    )
    return () => {
      live = false
    }
  }, [])

  const drop = (id: string) => setItems((list) => list.filter((i) => i.id !== id))

  async function answer(invitation: InvitationForMe, accept: boolean) {
    setBusy(invitation.id)
    setProblem(undefined)
    try {
      if (accept) {
        const trip = await tripService.acceptInvitation(invitation.id)
        return navigate(tripPath(trip.id))
      }
      await tripService.declineInvitation(invitation.id)
      drop(invitation.id)
    } catch (error) {
      const { status, code } = error as ApiError
      if (status === 404 || status === 409) {
        drop(invitation.id)
        setProblem('Lời mời không còn hiệu lực.')
      } else if (code === 'LIMIT_EXCEEDED') {
        setProblem('Chuyến đi đã đủ 20 người nên chưa vào được.')
      } else {
        setProblem('Chưa trả lời được lời mời. Thử lại sau.')
      }
    }
    setBusy(undefined)
  }

  if (!items.length && !problem) return null
  return (
    <section
      aria-label="Lời mời tham gia chuyến đi"
      className="space-y-2 rounded-3xl bg-white p-5 shadow-soft"
    >
      <h2 className="font-display text-lg font-bold text-ink">Lời mời tham gia</h2>
      <DialogProblem>{problem}</DialogProblem>
      <ul className="divide-y divide-line">
        {items.map((i) => {
          const owner = i.owner.displayName ?? 'Một thành viên Voyager'
          return (
            <li key={i.id} className="flex flex-wrap items-center gap-3 py-2.5">
              <PersonFace name={owner} avatarUrl={i.owner.avatarUrl} />
              <div className="min-w-0 flex-1 text-sm">
                <p className="text-ink-2">{owner} mời bạn tham gia</p>
                <p className="font-semibold text-ink">{i.trip.name}</p>
                <p className="text-xs text-ink-2">Vai trò: {TRIP_ROLE_LABELS[i.role]}</p>
              </div>
              <div className="flex gap-2">
                <Button
                  variant="ghost"
                  className="h-9 px-4"
                  aria-label={`Từ chối lời mời vào ${i.trip.name}`}
                  aria-disabled={busy === i.id}
                  onClick={() => busy !== i.id && void answer(i, false)}
                >
                  Từ chối
                </Button>
                <Button
                  className="h-9 px-4"
                  aria-label={`Chấp nhận lời mời vào ${i.trip.name}`}
                  aria-disabled={busy === i.id}
                  onClick={() => busy !== i.id && void answer(i, true)}
                >
                  Chấp nhận
                </Button>
              </div>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
