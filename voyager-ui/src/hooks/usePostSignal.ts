import { useEffect, useRef } from 'react'
import { postSignals } from '@/contexts/postSignals'

/** Gọi `reload` khi máy chủ báo file của bài, hay của một bình luận trong bài, đã xong hoặc hỏng. */
export function usePostSignal(postId: string, reload: (commentId: string | null) => void) {
  const latest = useRef(reload)
  useEffect(() => {
    latest.current = reload
  })
  useEffect(() => postSignals.listen(postId, (commentId) => latest.current(commentId)), [postId])
}
