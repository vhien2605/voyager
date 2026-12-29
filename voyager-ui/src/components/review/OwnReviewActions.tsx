import { useState } from 'react'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { ReviewForm } from '@/components/review/ReviewForm'
import { reviewService } from '@/services/reviewService'
import type { CriterionCode, MyReview } from '@/types/review'

/** Nút Sửa, Xoá cho đánh giá của mình, kèm hộp thoại của chúng. */
export function OwnReviewActions({
  placeId,
  reviewId,
  onChanged,
}: {
  placeId: string
  reviewId: string
  /** Đánh giá vừa đổi hoặc không còn: đọc lại. */
  onChanged: () => void
}) {
  const [editing, setEditing] = useState<{ mine: MyReview; criteria: CriterionCode[] }>()
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string>()

  const edit = async () => {
    setError(undefined)
    try {
      const [mine, rating] = await Promise.all([
        reviewService.getMine(placeId),
        reviewService.getRating(placeId),
      ])
      if (!mine) return onChanged()
      setEditing({ mine, criteria: rating.criteria.map((it) => it.code) })
    } catch {
      setError('Chưa mở được. Vui lòng thử lại.')
    }
  }

  return (
    <>
      <Button variant="soft" onClick={() => void edit()}>
        Sửa
      </Button>
      <Button variant="ghost" onClick={() => setDeleting(true)}>
        Xoá
      </Button>
      {error && (
        <span role="alert" className="self-center text-sm text-danger">
          {error}
        </span>
      )}
      {editing && (
        <ReviewForm
          placeId={placeId}
          criteria={editing.criteria}
          existing={editing.mine}
          onClose={() => setEditing(undefined)}
          onSaved={() => {
            setEditing(undefined)
            onChanged()
          }}
        />
      )}
      {deleting && (
        <ConfirmDialog
          title="Xoá đánh giá?"
          action="Xoá"
          run={() => reviewService.remove(reviewId)}
          onClose={() => setDeleting(false)}
          onDone={() => {
            setDeleting(false)
            onChanged()
          }}
        >
          Sao, nhận xét, thẻ và ảnh sẽ bị xoá hẳn, không lấy lại được.
        </ConfirmDialog>
      )}
    </>
  )
}
