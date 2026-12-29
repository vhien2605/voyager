import { useCallback, useEffect, useState } from 'react'
import { reviewService } from '@/services/reviewService'
import type { PlaceRating } from '@/types/review'

/** Điểm của một địa điểm, luôn lấy từ API. Đọc lại thì giữ số cũ tới khi có số mới. */
export function usePlaceRating(placeId: string) {
  const [round, setRound] = useState(0)
  const [state, setState] = useState<{ placeId: string; data?: PlaceRating; failed: boolean }>()

  useEffect(() => {
    let current = true
    reviewService.getRating(placeId).then(
      (data) => current && setState({ placeId, data, failed: false }),
      () =>
        current &&
        setState((old) => ({
          placeId,
          data: old?.placeId === placeId ? old.data : undefined,
          failed: true,
        })),
    )
    return () => {
      current = false
    }
  }, [placeId, round])

  const shown = state?.placeId === placeId ? state : undefined
  return {
    data: shown?.data,
    failed: shown?.failed ?? false,
    reload: useCallback(() => setRound((n) => n + 1), []),
  }
}
