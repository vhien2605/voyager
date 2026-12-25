import { ConfirmDialog } from '@/components/common/ConfirmDialog'

/** Hỏi lại trước khi xoá, kèm số câu trả lời sẽ mất theo. */
export function DeleteCommentDialog({
  replies,
  onDelete,
  onClose,
}: {
  replies: number
  onDelete: () => Promise<void>
  onClose: () => void
}) {
  return (
    <ConfirmDialog
      title={replies ? `Xoá bình luận này và ${replies} câu trả lời?` : 'Xoá bình luận này?'}
      action="Xoá"
      failed="Chưa xoá được. Vui lòng thử lại."
      run={onDelete}
      onClose={onClose}
      onDone={onClose}
    >
      Không thể hoàn tác.
    </ConfirmDialog>
  )
}
