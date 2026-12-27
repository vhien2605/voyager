import { useCallback, useEffect, useState } from 'react'
import { tripService } from '@/services/tripService'
import type { ItineraryView } from '@/types/trip'

type State = { id: string; view?: ItineraryView; failed?: boolean }

/**
 * Lịch trình hiện hành của một Trip (03-design §Frontend): tải khi đổi Trip, `show` sau mỗi lệnh
 * ghi (máy chủ trả lịch trình mới), `reload` khi Trip đổi ngày hoặc bị người khác sửa.
 */
export function useItinerary(tripId: string) {
  const [state, setState] = useState<State>()

  const load = useCallback(
    (live: () => boolean = () => true) =>
      tripService.getItinerary(tripId).then(
        (view) => live() && setState({ id: tripId, view }),
        () => live() && setState({ id: tripId, failed: true }),
      ),
    [tripId],
  )

  useEffect(() => {
    let live = true
    void load(() => live)
    return () => {
      live = false
    }
  }, [load])

  const current = state?.id === tripId ? state : undefined
  return {
    view: current?.view,
    failed: current?.failed ?? false,
    show: (view: ItineraryView) => setState({ id: tripId, view }),
    reload: () => void load(),
  }
}
