import { useCallback, useEffect, useRef, useState } from 'react'
import { messageService } from '@/services/messageService'
import type { ApiError, ChatMessage, Conversation } from '@/types/api'
import { gapAfter, mergeMessages } from '@/utils/chat'

export interface PendingMessage {
  clientMessageId: string
  text: string
  createdAt: string
  status: 'sending' | 'failed' | 'limited'
  retryAt?: string
}

const gone = ({ status }: ApiError) => status === 404 || status === 400

/** Tải và gửi tin của một cuộc trò chuyện. Đổi cuộc thì component dùng hook phải đổi `key`,
 *  để câu trả lời của cuộc trước không lọt sang. */
export function useChat(id: string) {
  const [conversation, setConversation] = useState<Conversation>()
  const [messages, setMessages] = useState<ChatMessage[]>()
  const [pending, setPending] = useState<PendingMessage[]>([])
  const [missing, setMissing] = useState(false)
  // Hai lỗi tách nhau: hỏi cuộc được không có nghĩa là tin đã tải được.
  const [askFailed, setAskFailed] = useState(false)
  const [loadFailed, setLoadFailed] = useState(false)
  const [older, setOlder] = useState<'idle' | 'loading' | 'failed'>('idle')
  /** Đếm số lần bấm gửi, để khung tin cuộn xuống đáy. */
  const [sent, setSent] = useState(0)
  const [announcement, setAnnouncement] = useState('')
  const items = useRef<ChatMessage[]>([])
  const lastSeq = useRef(0)
  const queue = useRef(Promise.resolve())
  const loadingOlder = useRef(false)
  const catching = useRef(false)
  /** Số lần máy chủ từ chối gửi: câu trả lời hỏi trước đó không được mở lại ô soạn. */
  const refusals = useRef(0)
  const asks = useRef(0)

  const receive = useCallback((incoming: ChatMessage[], last = 0) => {
    items.current = mergeMessages(items.current, incoming)
    lastSeq.current = Math.max(lastSeq.current, last, items.current.at(-1)?.seq ?? 0)
    setMessages(items.current)
    const stored = new Set(incoming.map((it) => it.clientMessageId))
    setPending((list) => list.filter((it) => !stored.has(it.clientMessageId)))
  }, [])

  const fail = useCallback((error: ApiError, mark: (failed: boolean) => void) => {
    if (gone(error)) setMissing(true)
    else mark(true)
  }, [])

  const ask = useCallback(() => {
    const mine = ++asks.current
    const refused = refusals.current
    messageService.getConversation(id).then(
      (found) => {
        if (mine !== asks.current) return
        setConversation(refused === refusals.current ? found : { ...found, canSend: false })
        setAskFailed(false)
      },
      (error: ApiError) => mine === asks.current && fail(error, setAskFailed),
    )
  }, [id, fail])

  const newest = useCallback(() => {
    messageService.getMessages(id).then(
      (found) => {
        receive(found.items, found.lastSeq)
        setLoadFailed(false)
      },
      (error: ApiError) => fail(error, setLoadFailed),
    )
  }, [id, receive, fail])

  useEffect(() => {
    ask()
    newest()
    const back = () => document.visibilityState === 'visible' && ask()
    document.addEventListener('visibilitychange', back)
    return () => document.removeEventListener('visibilitychange', back)
  }, [ask, newest])

  // Vừa mất quyền gửi thì báo cho trình đọc màn hình: tiêu điểm có thể đang ở nơi khác.
  const couldSend = useRef(false)
  useEffect(() => {
    const can = conversation?.canSend === true
    if (couldSend.current && !can) {
      setAnnouncement('Ô soạn vừa khoá, bạn không gửi được tin nhắn nữa.')
    }
    couldSend.current = can
  }, [conversation?.canSend])

  /** Lấy các tin còn thiếu ở giữa hoặc ở cuối, ví dụ người kia viết xen vào trước tin vừa gửi. */
  const catchUp = async () => {
    if (catching.current) return
    catching.current = true
    let stuck = false
    try {
      for (;;) {
        const after = gapAfter(items.current, lastSeq.current)
        if (after === undefined) break
        const found = await messageService.getMessages(id, { after })
        receive(found.items, found.lastSeq)
        if (found.items.length === 0) break
        // Trang có tin mà chỗ hở vẫn nguyên: hỏi nữa cũng vậy, để người dùng tự thử lại.
        if (gapAfter(items.current, lastSeq.current) === after) {
          stuck = true
          break
        }
      }
      setLoadFailed(stuck)
    } catch (error) {
      fail(error as ApiError, setLoadFailed)
    }
    catching.current = false
  }

  const loadOlder = async () => {
    const first = items.current[0]?.seq
    if (loadingOlder.current || !first || first <= 1) return
    loadingOlder.current = true
    setOlder('loading')
    try {
      const found = await messageService.getMessages(id, { before: first })
      receive(found.items, found.lastSeq)
      setOlder('idle')
    } catch {
      setOlder('failed')
    }
    loadingOlder.current = false
  }

  const mark = (clientMessageId: string, changes: Partial<PendingMessage>) =>
    setPending((list) =>
      list.map((it) => (it.clientMessageId === clientMessageId ? { ...it, ...changes } : it)),
    )

  const refused = (error: ApiError, clientMessageId: string) => {
    if (error.status === 404) return setMissing(true)
    if (error.status === 429) {
      mark(clientMessageId, { status: 'limited', retryAt: error.retryAt })
      return setAnnouncement('Bạn gửi quá nhanh, một tin chưa được gửi.')
    }
    mark(clientMessageId, { status: 'failed' })
    setAnnouncement('Một tin chưa gửi được.')
    if (error.code !== 'NOT_MESSAGEABLE') return
    refusals.current++
    setConversation((it) => it && { ...it, canSend: false })
    // Chỉ lấy lời nhắc bỏ chặn; ô soạn mở lại khi mở lại trang hoặc quay lại tab.
    messageService.getConversation(id).then(
      ({ blockedByMe }) => setConversation((it) => it && { ...it, blockedByMe }),
      () => {},
    )
  }

  // Nối đuôi để tin đi lần lượt theo thứ tự gõ; lỗi của tin trước không chặn tin sau.
  const post = (clientMessageId: string, text: string) => {
    setSent((it) => it + 1)
    setAnnouncement('Đang gửi tin.')
    queue.current = queue.current.then(async () => {
      try {
        const stored = await messageService.send(id, clientMessageId, text)
        receive([stored])
        setAnnouncement('Đã gửi.')
        void catchUp()
      } catch (error) {
        refused(error as ApiError, clientMessageId)
      }
    })
  }

  const send = (text: string) => {
    // Một mã cho một tin, gửi lại dùng đúng mã cũ nên máy chủ không lưu hai lần.
    const clientMessageId = crypto.randomUUID()
    const createdAt = new Date().toISOString()
    setPending((list) => [...list, { clientMessageId, text, createdAt, status: 'sending' }])
    post(clientMessageId, text)
  }

  const resend = ({ clientMessageId, text }: PendingMessage) => {
    mark(clientMessageId, { status: 'sending' })
    post(clientMessageId, text)
  }

  const retry = () => {
    ask()
    if (messages) void catchUp()
    else newest()
  }

  return {
    conversation,
    messages,
    pending,
    missing,
    failed: askFailed || loadFailed,
    older,
    sent,
    announcement,
    loadOlder,
    send,
    resend,
    retry,
  }
}
