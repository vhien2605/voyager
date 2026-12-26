import { useCallback, useState } from 'react'
import { Button } from '@/components/common/Button'
import { ConfirmDialog } from '@/components/common/ConfirmDialog'
import { SearchProblem } from '@/components/social/SearchProblem'
import { useAsk } from '@/hooks/useAsk'
import { searchService } from '@/services/searchService'

/** Nút của kiểm duyệt viên: gỡ thẻ khỏi thịnh hành hoặc cho hiện lại. Đổi thẻ thì đổi `key`. */
export function TrendingControl({ tag }: { tag: string }) {
  const ask = useCallback(() => searchService.tagStatus(tag), [tag])
  const { data: hidden, error, retry, change } = useAsk(ask)
  const [asking, setAsking] = useState(false)

  if (error) {
    return <SearchProblem message="Chưa xem được trạng thái thịnh hành." onRetry={retry} />
  }
  if (hidden === undefined) return null

  const action = hidden ? 'Cho hiện lại' : 'Gỡ khỏi thịnh hành'
  return (
    <>
      <Button variant="outline" className="self-start" onClick={() => setAsking(true)}>
        {action}
      </Button>
      {asking && (
        <ConfirmDialog
          title={`${action}?`}
          action={hidden ? 'Cho hiện' : 'Gỡ'}
          run={() => (hidden ? searchService.showTag(tag) : searchService.hideTag(tag))}
          forbidden="Bạn không còn quyền kiểm duyệt."
          onClose={() => setAsking(false)}
          onDone={() => {
            change((it) => !it)
            setAsking(false)
          }}
        >
          {hidden
            ? `#${tag} sẽ lại được tính vào hộp thịnh hành và gợi ý.`
            : `#${tag} sẽ không còn trong hộp thịnh hành và gợi ý của mọi người. Bài và trang hashtag vẫn còn.`}
        </ConfirmDialog>
      )}
    </>
  )
}
