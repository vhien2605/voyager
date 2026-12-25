/** Chuyển tín hiệu `post.changed` từ kết nối realtime tới những thẻ đang hiện bài đó. */
type Heard = (commentId: string | null) => void

const listeners = new Map<string, Set<Heard>>()

export const postSignals = {
  /** Trả về hàm thôi nghe. */
  listen(postId: string, heard: Heard) {
    const set = listeners.get(postId) ?? new Set<Heard>()
    listeners.set(postId, set.add(heard))
    return () => {
      set.delete(heard)
      if (!set.size && listeners.get(postId) === set) listeners.delete(postId)
    }
  },
  tell({ postId, commentId }: { postId: string; commentId: string | null }) {
    listeners.get(postId)?.forEach((heard) => heard(commentId))
  },
}
