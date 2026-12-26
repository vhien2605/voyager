import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useLocation } from 'react-router'
import { useAuth } from '@/hooks/useAuth'
import type { ApiError } from '@/types/api'
import type { Post, PostPage } from '@/types/post'

export type ListedPage = PostPage & {
  /** Chưa có bạn và chưa theo dõi ai. */
  emptyCircle?: boolean
  /** Bài của người chưa quen: thẻ có nút Theo dõi. */
  followable?: string[]
}

export interface Entry {
  post: Post
  /** Vắng thì thẻ không có nút Theo dõi. */
  follow?: 'offer' | 'done'
}

interface List {
  entries: Entry[]
  /** undefined: chưa tải trang nào; null: hết. */
  next?: string | null
  emptyCircle?: boolean
}

/** Danh sách của các mục lịch sử đã rời, để quay lại thì thấy đúng chỗ cũ. */
const kept = new Map<string, { list: List; scroll: number; at: number }>()
/** Link ảnh ký sống từ 5 phút; cũ hơn thì tải lại từ đầu. */
const KEPT_FOR = 5 * 60_000

/** Tăng mỗi lần quên hết: danh sách đang hiện lúc đó cũng không được nhớ lại. */
let forgotten = 0

/** Bài đổi ở nơi khác: sửa trong mọi danh sách đang nhớ; không có `update` thì gỡ. */
export function changeKeptPost(id: string, update?: (post: Post) => Post) {
  kept.forEach((it) => {
    const { entries } = it.list
    it.list = {
      ...it.list,
      entries: update
        ? entries.map((e) => (e.post.id === id ? { ...e, post: update(e.post) } : e))
        : entries.filter((e) => e.post.id !== id),
    }
  })
}

/** Quan hệ với người khác vừa đổi (chặn, kết bạn…): bài được xem đã khác, tải lại hết. */
export function forgetKeptLists() {
  kept.clear()
  forgotten += 1
}

/** `load` phải giữ nguyên giữa các lần vẽ; đổi `name` thì phải đổi `key` của nơi dùng. */
export function usePostList(name: string, load: (cursor?: string) => Promise<ListedPage>) {
  const me = useAuth().user?.profile.sub
  const key = `${me}:${useLocation().key}:${name}`
  const [restored] = useState(() => {
    const found = kept.get(key)
    return found && Date.now() - found.at < KEPT_FOR ? found : undefined
  })
  const [born] = useState(() => forgotten)
  const [list, setList] = useState<List>(restored?.list ?? { entries: [] })
  const [failure, setFailure] = useState<ApiError>()
  const [loading, setLoading] = useState(false)
  // Cursor đã hỏi (null: chưa hỏi). Giữ cả sau khi có trả lời: trước lần vẽ kế, `more` cũ vẫn
  // mang cursor đó, và StrictMode thì chạy effect hai lần.
  const asked = useRef<string | null | undefined>(null)

  const latest = useRef({ key, list })
  useLayoutEffect(() => {
    latest.current = { key, list }
  })
  useLayoutEffect(() => {
    if (restored) window.scrollTo(0, restored.scroll)
    return () => {
      const { key, list } = latest.current
      if (list.next === undefined || born !== forgotten) return
      const at = Date.now()
      // Bỏ mục đã quá hạn, để Map không lớn mãi.
      kept.forEach((it, old) => at - it.at >= KEPT_FOR && kept.delete(old))
      kept.set(key, { list, scroll: window.scrollY, at })
    }
  }, [restored, born])

  const more = useCallback(async () => {
    if (list.next === null || asked.current === list.next) return
    asked.current = list.next
    setLoading(true)
    setFailure(undefined)
    try {
      const page = await load(list.next)
      setList((shown) => {
        const seen = new Set(shown.entries.map((it) => it.post.id))
        const fresh = page.items
          .filter((post) => !seen.has(post.id))
          .map((post) => ({
            post,
            follow: page.followable?.includes(post.id) ? ('offer' as const) : undefined,
          }))
        return {
          entries: [...shown.entries, ...fresh],
          next: page.nextCursor,
          emptyCircle: page.emptyCircle,
        }
      })
    } catch (error) {
      asked.current = null
      setFailure(error as ApiError)
    }
    setLoading(false)
  }, [load, list.next])

  const started = list.next !== undefined
  useEffect(() => {
    if (!started) void more()
    // Chỉ trang đầu; lỗi thì chờ người dùng bấm Thử lại.
  }, [started, load]) // eslint-disable-line react-hooks/exhaustive-deps

  const add = useCallback((post: Post) => {
    setList((shown) => ({
      ...shown,
      entries: [{ post }, ...shown.entries.filter((it) => it.post.id !== post.id)],
    }))
  }, [])
  // Danh sách đã rời cũng phải đổi theo, không thì bấm quay lại là thấy bài cũ.
  const change = useCallback((id: string, update: (post: Post) => Post) => {
    changeKeptPost(id, update)
    setList((shown) => ({
      ...shown,
      entries: shown.entries.map((it) =>
        it.post.id === id ? { ...it, post: update(it.post) } : it,
      ),
    }))
  }, [])
  const remove = useCallback((id: string) => {
    changeKeptPost(id)
    setList((shown) => ({ ...shown, entries: shown.entries.filter((it) => it.post.id !== id) }))
  }, [])

  /** Nút theo người đăng: mọi bài của họ đổi cùng lúc. */
  const setFollowing = useCallback((authorId: string, following: boolean) => {
    setList((shown) => ({
      ...shown,
      entries: shown.entries.map((it) =>
        it.follow && it.post.author.userId === authorId
          ? { ...it, follow: following ? 'done' : 'offer' }
          : it,
      ),
    }))
  }, [])
  /** Bỏ hết rồi tải lại từ trang đầu. */
  const reload = useCallback(() => {
    asked.current = null
    setFailure(undefined)
    setList({ entries: [] })
  }, [])

  return { ...list, failure, loading, more, add, change, remove, setFollowing, reload }
}
