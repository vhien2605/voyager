import { ConfirmDialog } from '@/components/common/ConfirmDialog'

/** Hỏi lại trước khi xoá, hay gỡ bình luận của người khác, kèm số câu trả lời sẽ mất theo. */
export function DeleteCommentDialog({
  replies,
  takedown,
  onDelete,
  onClose,
}: {
  replies: number
  takedown: boolean
  onDelete: () => Promise<void>
  onClose: () => void
}) {
  const what = replies ? `bình luận này và ${replies} câu trả lời?` : 'bình luận này?'
  return (
    <ConfirmDialog
      title={`${takedown ? 'Gỡ' : 'Xoá'} ${what}`}
      action={takedown ? 'Gỡ' : 'Xoá'}
      failed={`Chưa ${takedown ? 'gỡ' : 'xoá'} được. Vui lòng thử lại.`}
      forbidden={takedown ? 'Bạn không còn quyền gỡ nội dung' : undefined}
      run={onDelete}
      onClose={onClose}
      onDone={onClose}
    >
      {takedown ? 'Sẽ mất hẳn và người viết được báo. Không lấy lại được.' : 'Không thể hoàn tác.'}
    </ConfirmDialog>
  )
}
