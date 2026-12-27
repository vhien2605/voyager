import { useEffect, useState } from 'react'
import { Dialog } from '@/components/common/Dialog'
import { TripForm, type TripFormInitial } from '@/components/trip/TripForm'
import { tripService } from '@/services/tripService'
import type { Regions, TripInput } from '@/types/trip'

/** Hộp thoại tạo hoặc sửa Trip; tự tải danh sách vùng cho ô chọn điểm đến (ADR-030). */
export function TripFormDialog({
  title,
  initial,
  onSubmit,
  onClose,
}: {
  title: string
  initial?: TripFormInitial
  onSubmit: (input: TripInput) => Promise<void>
  onClose: () => void
}) {
  const [regions, setRegions] = useState<Regions | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let live = true
    tripService.getRegions().then(
      (result) => live && setRegions(result),
      () => live && setFailed(true),
    )
    return () => {
      live = false
    }
  }, [])

  return (
    <Dialog title={title} onClose={onClose} className="w-[min(36rem,calc(100%-2rem))]">
      <TripForm
        initial={initial}
        regions={regions}
        regionsFailed={failed}
        onSubmit={onSubmit}
        onCancel={onClose}
      />
    </Dialog>
  )
}
