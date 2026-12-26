import { useCallback, useEffect, useRef, useState } from 'react'
import { useChatStore } from '@/hooks/useChatStore'
import { messageService } from '@/services/messageService'
import type { ApiError, SearchFound, SearchHit, SearchPage } from '@/types/api'
import { fold } from '@/utils/chat'

const DELAY_MS = 300

export interface SearchScope {
  id: string
  name: string
}

export interface SearchView {
  /** `gone`: cuộc đang tìm không còn là của mình. */
  status: 'loading' | 'ready' | 'failed' | 'gone'
  conversations: SearchFound[]
  messages: SearchHit[]
  cursor: string | null
  more: 'idle' | 'loading' | 'failed'
  /** Trang đầu chưa tìm được trong tin nhắn; chỉ có cuộc trùng tên. */
  unavailable: boolean
  /** Số kết quả của trang đầu, để đọc một lần cho mỗi lần tìm. */
  total: string
}

export type MessageSearch = ReturnType<typeof useMessageSearch>

const EMPTY: SearchView = {
  status: 'loading',
  conversations: [],
  messages: [],
  cursor: null,
  more: 'idle',
  unavailable: false,
  total: '',
}

export const UNAVAILABLE = 'Tạm thời chưa tìm được trong tin nhắn'

const totalOf = ({ conversations, messages, nextCursor, messagesUnavailable }: SearchPage) => {
  // Không biết tin nhắn có hay không: không đọc "Tìm thấy 0 kết quả".
  if (messagesUnavailable) {
    const names = conversations.length
    return `${names ? `Tìm thấy ${names} kết quả. ` : ''}${UNAVAILABLE}.`
  }
  const count = conversations.length + messages.length
  return `Tìm thấy ${nextCursor ? 'hơn ' : ''}${count} kết quả.`
}

/** Tìm trong tin nhắn: 300 ms sau phím cuối; câu trả lời của từ cũ bị bỏ. Từ khoá chỉ ở đây và
 *  trong thân yêu cầu. */
export function useMessageSearch(conversationId?: string) {
  const store = useChatStore()
  const [text, setText] = useState('')
  const word = text.trim()
  // Cùng cách đếm với máy chủ: tối thiểu sau khi bỏ dấu, tối đa theo điểm mã.
  const problem = !word
    ? undefined
    : [...fold(word)].length < 2
      ? 'Gõ ít nhất 2 ký tự để tìm.'
      : [...word].length > 100
        ? 'Từ khoá tối đa 100 ký tự.'
        : undefined
  const key = word && !problem ? JSON.stringify([conversationId, word]) : undefined
  const [found, setFound] = useState<SearchView & { key: string }>()
  if (!key && found) setFound(undefined)
  /** Tăng khi từ hay phạm vi đổi: câu trả lời hỏi trước đó bị bỏ. */
  const turn = useRef(0)
  const paging = useRef(false)

  const take = useCallback(
    (page: SearchPage) =>
      store.learnPeople([
        ...page.people,
        ...page.conversations.flatMap((it) => (it.peer ? [it.peer] : [])),
      ]),
    [store],
  )

  const ask = useCallback(
    (key: string) => {
      const [scope, word] = JSON.parse(key) as [string | null, string]
      const mine = turn.current
      setFound({ ...EMPTY, key })
      messageService.search(word, scope ?? undefined).then(
        (page) => {
          if (mine !== turn.current) return
          take(page)
          setFound({
            key,
            status: 'ready',
            conversations: page.conversations,
            messages: page.messages,
            cursor: page.nextCursor,
            more: 'idle',
            unavailable: page.messagesUnavailable,
            total: totalOf(page),
          })
        },
        ({ status }: ApiError) => {
          if (mine !== turn.current) return
          setFound({ ...EMPTY, key, status: status === 404 ? 'gone' : 'failed' })
        },
      )
    },
    [take],
  )

  useEffect(() => {
    turn.current++
    paging.current = false
    if (!key) return
    const timer = setTimeout(() => ask(key), DELAY_MS)
    return () => clearTimeout(timer)
  }, [key, ask])

  // Đang chờ hỏi từ mới thì không để kết quả của từ cũ trên màn hình.
  const results: SearchView | undefined =
    key && found ? (found.key === key ? found : EMPTY) : undefined

  const loadMore = () => {
    if (!key || found?.key !== key || !found.cursor || paging.current) return
    paging.current = true
    const mine = turn.current
    setFound({ ...found, more: 'loading' })
    // Giữ các tin đang có và con trỏ để hỏi lại đúng trang đó.
    const failed = () => {
      if (mine !== turn.current) return
      paging.current = false
      setFound((old) => old && { ...old, more: 'failed' })
    }
    messageService.search(word, conversationId, found.cursor).then((page) => {
      if (mine !== turn.current) return
      if (page.messagesUnavailable) return failed()
      paging.current = false
      take(page)
      setFound(
        (old) =>
          old && {
            ...old,
            messages: [...old.messages, ...page.messages],
            cursor: page.nextCursor,
            more: 'idle',
          },
      )
    }, failed)
  }

  return {
    text,
    setText,
    problem,
    results,
    loadMore,
    retry: () => {
      if (key) ask(key)
    },
  }
}
