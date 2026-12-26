import { useEffect, useRef, useState } from 'react'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { Button } from '@/components/common/Button'
import { Dialog } from '@/components/common/Dialog'
import { inputClass } from '@/components/common/Field'
import { useFriends } from '@/hooks/useFriends'
import { messageService } from '@/services/messageService'
import type { ApiError, ChatPerson, ConversationSummary } from '@/types/api'
import { checkText, fold, MAX_TEXT, personName } from '@/utils/chat'

/** Mọi trang cuộc trò chuyện, để ô tìm thấy cả cuộc cũ. */
function useConversations() {
  const [found, setFound] = useState<{ rows: ConversationSummary[]; people: ChatPerson[] }>()
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let alive = true
    const load = async () => {
      const rows: ConversationSummary[] = []
      const people: ChatPerson[] = []
      let cursor: string | undefined
      do {
        const page = await messageService.getConversations(cursor)
        rows.push(...page.items)
        people.push(...page.people)
        cursor = page.nextCursor ?? undefined
      } while (alive && cursor)
      if (alive) setFound({ rows, people })
    }
    load().catch(() => alive && setFailed(true))
    return () => {
      alive = false
    }
  }, [attempt])

  const retry = () => {
    setFailed(false)
    setAttempt((it) => it + 1)
  }
  return { found, failed, retry }
}

interface Target {
  key: string
  name: string
  person?: ChatPerson
  /** Ảnh ghép của nhóm. */
  faces?: ChatPerson[]
  conversationId?: string
  /** Bạn chưa từng nhắn: mở cuộc trò chuyện trước. */
  userId?: string
}

type State = 'sending' | 'sent' | 'retry' | 'limited' | 'refused' | 'lost'

const PROBLEMS: Partial<Record<State, string>> = {
  retry: 'Chưa gửi được.',
  limited: 'Bạn gửi quá nhanh. Thử lại sau ít phút.',
  refused: 'Bạn không thể gửi tin nhắn trong cuộc trò chuyện này.',
  lost: 'Không còn cuộc trò chuyện này.',
}

function problemOf({ status, code }: ApiError): State {
  if (status === 403) return 'refused'
  if (status === 429) return 'limited'
  return status === 404 && code !== 'POST_UNAVAILABLE' ? 'lost' : 'retry'
}

/** Gửi thẻ một bài vào các cuộc trò chuyện, lần lượt từng nơi. */
export function SendPostDialog({
  postId,
  onGone,
  onClose,
}: {
  postId: string
  onGone: () => void
  onClose: () => void
}) {
  const conversations = useConversations()
  const friends = useFriends()
  const [query, setQuery] = useState('')
  const [text, setText] = useState('')
  const [states, setStates] = useState<Record<string, State>>({})
  /** Mỗi nơi nhận một mã cho cả lần mở: thử lại không ra hai tin. */
  const ids = useRef(new Map<string, string>())
  const sending = useRef(new Set<string>())
  const tooLong = checkText(text).length > MAX_TEXT

  const rows = conversations.found?.rows ?? []
  const people = new Map(conversations.found?.people.map((it) => [it.userId, it]))
  const written = new Set(rows.flatMap((it) => (it.peer ? [it.peer.userId] : [])))
  // Chờ biết các cuộc đã có rồi mới liệt kê bạn, để một người không hiện hai dòng.
  const others =
    conversations.found || conversations.failed
      ? (friends.friends ?? []).filter((it) => !written.has(it.userId))
      : []
  const targets: Target[] = [
    ...rows.map((it) => ({
      key: it.id,
      conversationId: it.id,
      name: it.name ?? personName(it.peer ?? undefined),
      person: it.peer ?? undefined,
      faces: it.kind === 'GROUP' ? it.faces.flatMap((id) => people.get(id) ?? []) : undefined,
    })),
    ...others.map((it) => ({
      key: it.userId,
      userId: it.userId,
      name: it.displayName,
      person: it,
    })),
  ]
  const wanted = fold(query.trim())
  const shown = targets.filter((it) => fold(it.name).includes(wanted))
  const loading =
    (!conversations.found && !conversations.failed) || (!friends.friends && !friends.failed)

  const send = async ({ key, conversationId, userId }: Target) => {
    // ref chứ không phải state: bấm đúp tới trước khi vẽ lại.
    if (sending.current.has(key) || tooLong) return
    sending.current.add(key)
    const mark = (state: State) => setStates((old) => ({ ...old, [key]: state }))
    mark('sending')
    const messageId = ids.current.get(key) ?? crypto.randomUUID()
    ids.current.set(key, messageId)
    try {
      const to = conversationId ?? (await messageService.openDirect(userId!)).id
      await messageService.sharePost(to, messageId, text.trim() ? text : '', postId)
      mark('sent')
    } catch (failure) {
      if ((failure as ApiError).code === 'POST_UNAVAILABLE') return onGone()
      mark(problemOf(failure as ApiError))
    }
    sending.current.delete(key)
  }

  return (
    <Dialog title="Gửi trong tin nhắn" onClose={onClose}>
      <textarea
        aria-label="Lời nhắn"
        placeholder="Viết lời nhắn (không bắt buộc)"
        dir="auto"
        rows={2}
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="mt-3 w-full resize-none rounded-2xl border border-line px-4 py-2 focus-visible:shadow-focus focus-visible:outline-none"
      />
      {tooLong && <p className="text-xs text-danger">Lời nhắn dài quá {MAX_TEXT} ký tự.</p>}
      <input
        data-safe
        type="search"
        aria-label="Tìm người nhận"
        placeholder="Tìm người, nhóm"
        value={query}
        onChange={(event) => setQuery(event.target.value)}
        className={`mt-2 ${inputClass}`}
      />
      <div className="mt-2 h-[35dvh] max-h-72 overflow-y-auto rounded-2xl border border-line p-1">
        {(conversations.failed || friends.failed) && (
          <div role="alert" className="p-2 text-sm text-danger">
            <p>Chưa tải được đủ danh sách.</p>
            <Button
              variant="outline"
              className="mt-2"
              onClick={() => {
                if (conversations.failed) conversations.retry()
                if (friends.failed) friends.retry()
              }}
            >
              Tải lại
            </Button>
          </div>
        )}
        {loading && <p className="p-2 text-sm text-ink-2">Đang tải…</p>}
        {!loading && shown.length === 0 && (
          <p className="p-2 text-sm text-ink-2">
            {targets.length ? 'Không tìm thấy ai.' : 'Bạn chưa có cuộc trò chuyện hay bạn bè nào.'}
          </p>
        )}
        <ul>
          {shown.map((it) => {
            const state = states[it.key]
            const final = state === 'sent' || state === 'refused' || state === 'lost'
            return (
              <li key={it.key} className="rounded-2xl p-2">
                <div className="flex items-center gap-3">
                  <span aria-hidden className="flex">
                    {it.faces ? (
                      <GroupAvatar people={it.faces} />
                    ) : (
                      <ChatAvatar person={it.person} size={8} />
                    )}
                  </span>
                  <bdi className="min-w-0 flex-1 truncate text-sm font-semibold">{it.name}</bdi>
                  {state === 'sent' && (
                    <span role="status" className="text-sm font-semibold text-ink-2">
                      Đã gửi
                    </span>
                  )}
                  {!final && (
                    <Button
                      variant="soft"
                      aria-label={`${state === 'retry' || state === 'limited' ? 'Thử lại' : 'Gửi'} ${it.name}`}
                      aria-disabled={state === 'sending' || tooLong}
                      onClick={() => void send(it)}
                    >
                      {state === 'sending'
                        ? 'Đang gửi…'
                        : state === 'retry' || state === 'limited'
                          ? 'Thử lại'
                          : 'Gửi'}
                    </Button>
                  )}
                </div>
                {state && PROBLEMS[state] && (
                  <p role="alert" className="mt-1 text-right text-xs text-danger">
                    {PROBLEMS[state]}
                  </p>
                )}
              </li>
            )
          })}
        </ul>
      </div>
      <div className="mt-4 flex justify-end">
        <Button variant="ghost" onClick={onClose}>
          Xong
        </Button>
      </div>
    </Dialog>
  )
}
