import { useLayoutEffect, useRef, useState, type RefObject } from 'react'
import { reactionService } from '@/services/reactionService'
import type { ApiError } from '@/types/api'
import type { ReactionKind, Reactions } from '@/types/post'

export interface ReactionTarget {
  type: 'post' | 'comment'
  id: string
}

export interface ReactionProps {
  target: ReactionTarget
  reactions: Reactions
  onChange: (reactions: Reactions) => void
  /** Bài hoặc bình luận không còn xem được. */
  onGone: () => void
}

/** Bấm liên tiếp trong khoảng này chỉ gửi trạng thái cuối. */
const WAIT = 300

type Ui = RefObject<{
  onChange: ReactionProps['onChange']
  onGone: ReactionProps['onGone']
  fail: (message: string | undefined) => void
}>

interface Change {
  /** Trạng thái máy chủ đã xác nhận: lỗi thì trở về đây. */
  saved: Reactions
  shown: Reactions
  ui: Ui
  timer?: number
  sending: boolean
}

// Ngoài component: một chỗ hiện ở hai nơi, hay bị vẽ lại từ đầu, vẫn không có hai yêu cầu cùng lúc.
const changes = new Map<string, Change>()

const seconds = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium', hour12: false })

function problem({ status, retryAt }: ApiError) {
  if (status === 0) return 'Không có kết nối. Chưa lưu được cảm xúc.'
  if (status === 429) {
    const from = retryAt ? `từ ${seconds.format(new Date(retryAt))}` : 'sau ít phút'
    return `Bạn bày tỏ quá nhanh. Làm tiếp được ${from}.`
  }
  if (status === 503) return 'Máy chủ đang bận. Chưa lưu được cảm xúc, vui lòng thử lại sau.'
  return 'Chưa lưu được cảm xúc. Vui lòng thử lại.'
}

function withMine({ total, counts, mine }: Reactions, next: ReactionKind | null): Reactions {
  const changed = { ...counts }
  if (mine) changed[mine] -= 1
  if (next) changed[next] += 1
  return { total: total - (mine ? 1 : 0) + (next ? 1 : 0), counts: changed, mine: next }
}

function schedule(key: string, target: ReactionTarget, change: Change) {
  clearTimeout(change.timer)
  change.timer = window.setTimeout(() => void send(key, target, change), WAIT)
}

async function send(key: string, target: ReactionTarget, change: Change) {
  const want = change.shown.mine
  if (want === change.saved.mine) {
    changes.delete(key)
    return
  }
  change.sending = true
  try {
    change.saved = want
      ? await reactionService.put(target, want)
      : await reactionService.remove(target)
  } catch (failure) {
    changes.delete(key)
    const { onChange, onGone, fail } = change.ui.current
    if ((failure as ApiError).status === 404) return onGone()
    onChange(change.saved)
    fail(problem(failure as ApiError))
    return
  }
  change.sending = false
  // Số theo máy chủ; cảm xúc theo lần bấm cuối, có thể đã đổi trong lúc chờ.
  change.shown = withMine(change.saved, change.shown.mine)
  change.ui.current.onChange(change.shown)
  if (change.shown.mine === change.saved.mine) changes.delete(key)
  else schedule(key, target, change)
}

/** Đổi cảm xúc của mình ở một bài hay bình luận: hiện ngay, gửi sau. */
export function useReaction({ target, reactions, onChange, onGone }: ReactionProps) {
  const [error, setError] = useState<string>()
  const ui = useRef({ onChange, onGone, fail: setError })
  useLayoutEffect(() => {
    ui.current = { onChange, onGone, fail: setError }
  })

  const react = (mine: ReactionKind | null) => {
    const key = `${target.type}:${target.id}`
    let change = changes.get(key)
    if (!change) {
      change = { saved: reactions, shown: reactions, ui, sending: false }
      changes.set(key, change)
    }
    change.ui = ui
    change.shown = withMine(change.shown, mine)
    setError(undefined)
    onChange(change.shown)
    // Đang gửi thì câu trả lời về sẽ gửi tiếp.
    if (!change.sending) schedule(key, target, change)
  }

  return { react, error, dismiss: () => setError(undefined) }
}
