import { useCallback, useEffect, useState } from 'react'
import type { ApiError } from '@/types/api'

/** Hỏi một lần khi hiện ra và mỗi lần thử lại. `ask` phải giữ nguyên giữa các lần vẽ. */
export function useAsk<T>(ask: () => Promise<T>) {
  const [answer, setAnswer] = useState<{ data?: T; error?: ApiError }>({})
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    ask().then(
      (data) => active && setAnswer({ data }),
      (error: ApiError) => active && setAnswer({ error }),
    )
    return () => {
      active = false
    }
  }, [ask, attempt])

  const retry = () => {
    setAnswer({})
    setAttempt((it) => it + 1)
  }
  const change = useCallback(
    (update: (data: T) => T) =>
      setAnswer((it) => (it.data === undefined ? it : { data: update(it.data) })),
    [],
  )
  return { ...answer, retry, change }
}
