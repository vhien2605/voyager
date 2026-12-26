import { useCallback, useEffect, useRef, useState } from 'react'
import { usePostSignal } from '@/hooks/usePostSignal'
import { commentService } from '@/services/commentService'
import type { ApiError } from '@/types/api'
import type { PostComment } from '@/types/post'

export interface Branch {
  items: PostComment[]
  /** Con trỏ của trang sau; null khi đã hết hoặc chưa tải. */
  cursor: string | null
  loaded: boolean
  loading: boolean
  failed: boolean
}

const EMPTY: Branch = { items: [], cursor: null, loaded: false, loading: false, failed: false }

const older = (a: PostComment, b: PostComment) =>
  Date.parse(a.createdAt) - Date.parse(b.createdAt) || a.id.localeCompare(b.id)
const newer = (a: PostComment, b: PostComment) => older(b, a)

/** Cái đã biết giữ nguyên, nên trang sau không làm một bình luận hiện hai lần. */
function merge(known: PostComment[], more: PostComment[], order: typeof older) {
  const ids = new Set(known.map((it) => it.id))
  return [...known, ...more.filter((it) => !ids.has(it.id))].sort(order)
}

/** Bình luận của một bài. Nơi dùng dựng lại (`key`) khi sang bài khác. */
export function useComments(postId: string, focusId: string | undefined, onGone: () => void) {
  const [roots, setRoots] = useState<PostComment[]>([])
  const [cursor, setCursor] = useState<string | null>(null)
  const [status, setStatus] = useState<'loading' | 'ready' | 'failed'>('loading')
  const [more, setMore] = useState<'idle' | 'loading' | 'failed'>('idle')
  const [branches, setBranches] = useState<Record<string, Branch>>({})
  /** Bình luận gốc mở từ chuông, đứng trên đầu. */
  const [pinned, setPinned] = useState<string>()
  const [missing, setMissing] = useState(false)
  const busy = useRef(new Set<string>())
  const gone = useRef(onGone)
  useEffect(() => {
    gone.current = onGone
  })

  const lost = useCallback((error: unknown) => {
    if ((error as ApiError).code !== 'POST_UNAVAILABLE') return false
    gone.current()
    return true
  }, [])

  /** Không có con trỏ là trang đầu. */
  const load = useCallback(
    async (after?: string) => {
      if (busy.current.has('')) return
      busy.current.add('')
      if (after) setMore('loading')
      else setStatus('loading')
      try {
        const page = await (after
          ? commentService.list(postId, after)
          : commentService.list(postId))
        setRoots((old) => merge(old, page.items, newer))
        setCursor(page.nextCursor)
        setStatus('ready')
        setMore('idle')
      } catch (error) {
        lost(error)
        if (after) setMore('failed')
        else setStatus('failed')
      } finally {
        busy.current.delete('')
      }
    },
    [postId, lost],
  )

  const patch = useCallback((rootId: string, change: (old: Branch) => Partial<Branch>) => {
    setBranches((all) => {
      const old = all[rootId] ?? EMPTY
      return { ...all, [rootId]: { ...old, ...change(old) } }
    })
  }, [])

  const dropRoot = useCallback((id: string) => {
    setRoots((old) => old.filter((it) => it.id !== id))
    setBranches(({ [id]: _, ...rest }) => rest)
  }, [])

  const loadReplies = useCallback(
    async (rootId: string, after?: string) => {
      if (busy.current.has(rootId)) return
      busy.current.add(rootId)
      patch(rootId, () => ({ loading: true, failed: false }))
      try {
        const page = await commentService.replies(rootId, after)
        patch(rootId, (old) => ({
          items: merge(old.items, page.items, older),
          cursor: page.nextCursor,
          loaded: true,
          loading: false,
        }))
      } catch (error) {
        if (lost(error)) return
        if ((error as ApiError).code === 'COMMENT_UNAVAILABLE') return dropRoot(rootId)
        patch(rootId, () => ({ loading: false, failed: true }))
      } finally {
        busy.current.delete(rootId)
      }
    },
    [patch, dropRoot, lost],
  )

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => {
    if (!focusId) return
    let left = false
    setMissing(false)
    commentService.get(focusId).then(
      ({ comment, root }) => {
        if (left) return
        // Địa chỉ ghép bình luận của bài khác vào bài này.
        if (comment.postId !== postId) return setMissing(true)
        const top = root ?? comment
        setRoots((old) => merge(old, [top], newer))
        setPinned(top.id)
        if (!root) return
        patch(top.id, (old) => ({ items: merge(old.items, [comment], older) }))
        void loadReplies(top.id)
      },
      (error) => {
        if (!left && !lost(error)) setMissing(true)
      },
    )
    return () => {
      left = true
    }
  }, [focusId, postId, patch, loadReplies, lost])

  /** Bình luận của chính mình vừa lưu. */
  const add = (comment: PostComment) => {
    const { rootId } = comment
    if (!rootId) return setRoots((old) => merge(old, [comment], newer))
    setRoots((old) =>
      old.map((it) => (it.id === rootId ? { ...it, replyCount: it.replyCount + 1 } : it)),
    )
    patch(rootId, (old) => ({ items: merge(old.items, [comment], older) }))
    if (!branches[rootId]?.loaded) void loadReplies(rootId)
  }

  const revise = useCallback((id: string, make: (old: PostComment) => PostComment) => {
    const apply = (list: PostComment[]) => list.map((it) => (it.id === id ? make(it) : it))
    setRoots(apply)
    setBranches((all) =>
      Object.fromEntries(
        Object.entries(all).map(([key, it]) => [key, { ...it, items: apply(it.items) }]),
      ),
    )
  }, [])
  const update = (id: string, change: Partial<PostComment>) =>
    revise(id, (it) => ({ ...it, ...change }))

  /** Đang đọc lại bình luận nào: nhiều nơi cùng hỏi thì chỉ gửi một lần. */
  const reading = useRef(new Map<string, Promise<PostComment>>())
  const reread = useCallback(
    (id: string) => {
      let asked = reading.current.get(id)
      if (!asked) {
        asked = commentService
          .get(id)
          .then(
            ({ comment }) => {
              // Câu trả lời chậm không được đè bản sửa mới hơn.
              revise(id, (shown) => (comment.version >= shown.version ? comment : shown))
              return comment
            },
            (error) => {
              lost(error)
              throw error
            },
          )
          .finally(() => reading.current.delete(id))
        reading.current.set(id, asked)
      }
      return asked
    },
    [revise, lost],
  )

  // Ảnh của bình luận đã xử lý xong hoặc hỏng. Câu trả lời đang bay có thể cũ hơn tín hiệu: chờ nó
  // xong rồi hỏi lại.
  usePostSignal(postId, (commentId) => {
    if (!commentId) return
    void Promise.resolve(reading.current.get(commentId))
      .catch(() => {})
      .then(() => reread(commentId))
      // Lỗi thì lần tải sau sẽ thấy.
      .catch(() => {})
  })

  const remove = ({ id, rootId }: PostComment) => {
    if (!rootId) return dropRoot(id)
    setRoots((old) =>
      old.map((it) => (it.id === rootId ? { ...it, replyCount: it.replyCount - 1 } : it)),
    )
    patch(rootId, (old) => ({ items: old.items.filter((it) => it.id !== id) }))
  }

  const top = roots.find((it) => it.id === pinned)

  return {
    roots: top ? [top, ...roots.filter((it) => it !== top)] : roots,
    cursor,
    status,
    more,
    branches,
    missing,
    load,
    loadReplies,
    add,
    update,
    reread,
    remove,
  }
}
