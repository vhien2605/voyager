import { useCallback, useEffect, useRef, useState } from 'react'
import { postService, type PostCardAnswer } from '@/services/postService'

/** Trống là đang hỏi. */
export type CardState = PostCardAnswer | 'failed' | undefined

/** Một lần hỏi nhiều nhất chừng này thẻ. */
const BATCH = 20

/** Thẻ của các bài đang hiện trong một cuộc trò chuyện: mỗi mã hỏi một lần, nhớ tới khi đổi cuộc. */
export function usePostCards(ids: string[]) {
  const [cards, setCards] = useState<Record<string, CardState>>({})
  const asked = useRef(new Set<string>())
  /** Tăng để hỏi lại những mã đã hỏng. */
  const [round, setRound] = useState(0)

  const ask = useCallback(async (batch: string[]) => {
    const answers = await postService.cards(batch).catch(() => undefined)
    setCards((old) => {
      const next = { ...old }
      for (const id of batch) {
        next[id] = answers
          ? (answers.find((it) => it.id === id) ?? { id, available: false, post: null })
          : 'failed'
      }
      return next
    })
    return answers
  }, [])

  const wanted = ids.join()
  useEffect(() => {
    const fresh = [...new Set(wanted.split(','))].filter((id) => id && !asked.current.has(id))
    fresh.forEach((id) => asked.current.add(id))
    for (let from = 0; from < fresh.length; from += BATCH) {
      void ask(fresh.slice(from, from + BATCH))
    }
  }, [wanted, round, ask])

  const retry = () => {
    const failed = Object.keys(cards).filter((id) => cards[id] === 'failed')
    failed.forEach((id) => asked.current.delete(id))
    setCards((old) => {
      const next = { ...old }
      failed.forEach((id) => delete next[id])
      return next
    })
    setRound((it) => it + 1)
  }

  /** Link ảnh hết hạn: hỏi lại đúng một thẻ. */
  const renew = (id: string) => ask([id])

  return { cards, retry, renew }
}
