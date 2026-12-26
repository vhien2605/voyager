import { useCallback, useEffect, useRef, type ReactNode, type RefObject } from 'react'
import { Link, useLocation } from 'react-router'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { Button } from '@/components/common/Button'
import { conversationPath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import { UNAVAILABLE, type MessageSearch, type SearchScope } from '@/hooks/useMessageSearch'
import type { SearchFound, SearchHit } from '@/types/api'
import { listTime, messageTime, personName, RECALLED } from '@/utils/chat'

/** Ô tìm trên đầu cột trái, cùng dòng nói đang tìm trong cuộc nào. */
export function SearchBar({
  search,
  scope,
  inputRef,
  onClear,
  onWiden,
}: {
  search: MessageSearch
  scope?: SearchScope
  inputRef: RefObject<HTMLInputElement | null>
  onClear: () => void
  onWiden: () => void
}) {
  return (
    <div role="search" className="border-b border-line p-2">
      <div className="flex h-10 items-center gap-2 rounded-full bg-canvas px-3 focus-within:shadow-focus">
        <span aria-hidden className="material-symbols-outlined text-ink-2">
          search
        </span>
        <input
          ref={inputRef}
          type="search"
          aria-label="Tìm trong tin nhắn"
          placeholder="Tìm trong tin nhắn"
          value={search.text}
          onChange={({ target }) => search.setText(target.value)}
          className="min-w-0 flex-1 bg-transparent text-sm outline-none [&::-webkit-search-cancel-button]:hidden"
        />
        {search.text && (
          <button
            type="button"
            aria-label="Xoá từ khoá"
            onClick={onClear}
            className="-mr-2 grid size-8 shrink-0 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
          >
            <span aria-hidden className="material-symbols-outlined">
              close
            </span>
          </button>
        )}
      </div>
      {scope && (
        <div className="mt-2 flex flex-wrap items-center justify-between gap-2 text-sm">
          <p className="min-w-0 pl-1 wrap-anywhere text-ink-2">
            Đang tìm trong <bdi className="font-semibold text-ink">{scope.name}</bdi>
          </p>
          <Button variant="soft" onClick={onWiden} className="whitespace-nowrap">
            Tìm trong tất cả
          </Button>
        </div>
      )}
      {search.problem && <p className="mt-2 px-1 text-sm text-ink-2">{search.problem}</p>}
      {/* Có từ lúc gõ, trước khi kết quả về, để trình đọc màn hình nghe được khi chữ xuất hiện. */}
      {search.text && (
        <p role="status" className="sr-only">
          {search.results?.total}
        </p>
      )}
    </div>
  )
}

/** Một dòng kết quả: ảnh và tên cuộc trò chuyện, bên dưới là `children`. */
function Result({
  found,
  seq,
  activeId,
  time,
  children,
}: {
  found: SearchFound
  /** Tin cần tới; không có là chỉ mở cuộc. */
  seq?: number
  activeId?: string
  time?: string
  children?: ReactNode
}) {
  const store = useChatStore()
  const { state } = useLocation()
  // Quay lại chỉ lùi lịch sử khi trang trước là danh sách; cuộc đang mở thì giữ như cũ.
  const fromList = !activeId || (found.id === activeId && state?.fromList === true)
  return (
    <li>
      <Link
        to={conversationPath(found.id)}
        state={{ fromList, jump: seq }}
        className="flex items-center gap-3 rounded-2xl p-2 hover:bg-canvas focus-visible:shadow-[inset_0_0_0_2px_var(--color-primary)] focus-visible:outline-none"
      >
        {found.kind === 'GROUP' ? (
          <GroupAvatar people={found.faces.flatMap((id) => store.person(id) ?? [])} />
        ) : (
          <ChatAvatar person={found.peer ?? undefined} size={10} />
        )}
        <span className="min-w-0 flex-1">
          <bdi className="block truncate font-semibold">
            {found.name ?? personName(found.peer ?? undefined)}
          </bdi>
          {children && (
            <span className="flex gap-1 text-sm text-ink-2">
              <span className="line-clamp-2 min-w-0 wrap-anywhere">{children}</span>
              {time && (
                <span className="shrink-0" title={messageTime(time)}>
                  · {listTime(time)}
                </span>
              )}
            </span>
          )}
        </span>
      </Link>
    </li>
  )
}

function Hit({ hit, activeId }: { hit: SearchHit; activeId?: string }) {
  const myId = useAuth().user?.profile.sub
  const store = useChatStore()
  const { conversation, seq, senderId } = hit
  // Thu hồi sau lúc tìm: không để chữ cũ trên màn hình.
  const recalled = useChatSelector((it) => it.isRecalled(conversation.id, seq))
  return (
    <Result found={conversation} seq={seq} activeId={activeId} time={hit.sentAt}>
      {recalled ? (
        RECALLED
      ) : (
        <>
          <bdi>{senderId === myId ? 'Bạn' : personName(store.person(senderId))}</bdi>:{' '}
          <bdi>{hit.snippet}</bdi>
        </>
      )}
    </Result>
  )
}

const HEADING = 'px-2 pt-2 pb-1 text-sm font-bold text-ink-2'
const NOTE = 'p-2 text-ink-2'

/** Kết quả đứng thay danh sách; kéo tới cuối thì tải thêm. */
export function SearchResults({
  search,
  activeId,
  inputRef,
}: {
  search: MessageSearch
  activeId?: string
  inputRef: RefObject<HTMLInputElement | null>
}) {
  const { status, conversations, messages, cursor, more, unavailable } = search.results!
  const scroller = useRef<HTMLDivElement>(null)
  const end = useRef<HTMLDivElement | null>(null)
  const load = useRef(search.loadMore)
  useEffect(() => {
    load.current = search.loadMore
  })

  const next = status === 'ready' && cursor !== null
  useEffect(() => {
    if (!next || more !== 'idle') return
    const observer = new IntersectionObserver(
      (entries) => entries.some((it) => it.isIntersecting) && load.current(),
    )
    observer.observe(end.current!)
    return () => observer.disconnect()
  }, [next, more, messages.length])

  // Trang cuối về thì nút biến mất: đang giữ tiêu điểm thì chuyển tới kết quả cuối đang có.
  const moreBox = useCallback((node: HTMLDivElement | null) => {
    end.current = node
    return () => {
      if (!node?.contains(document.activeElement)) return
      const links = scroller.current?.querySelectorAll<HTMLElement>('a')
      links?.[links.length - 1]?.focus()
    }
  }, [])

  const retry = () => {
    search.retry()
    // Nút sắp biến mất.
    inputRef.current?.focus()
  }

  return (
    <div ref={scroller} className="min-h-0 flex-1 overflow-x-hidden overflow-y-auto p-2">
      {status === 'loading' && <p className={NOTE}>Đang tìm…</p>}
      {status === 'gone' && <p className={NOTE}>Bạn không còn xem được cuộc trò chuyện này.</p>}
      {status === 'failed' && (
        <div role="alert" className="rounded-2xl bg-danger-c p-3 text-sm text-danger">
          <p>Chưa tìm được. Kiểm tra mạng rồi thử lại.</p>
          <Button variant="outline" className="mt-2" onClick={retry}>
            Thử lại
          </Button>
        </div>
      )}
      {status === 'ready' && !unavailable && conversations.length + messages.length === 0 && (
        <p className={NOTE}>Không tìm thấy kết quả.</p>
      )}
      <nav aria-label="Kết quả tìm kiếm">
        {conversations.length > 0 && (
          <>
            <h3 className={HEADING}>Cuộc trò chuyện</h3>
            <ul className="space-y-1">
              {conversations.map((it) => (
                <Result key={it.id} found={it} activeId={activeId} />
              ))}
            </ul>
          </>
        )}
        {messages.length > 0 && (
          <>
            <h3 className={HEADING}>Tin nhắn</h3>
            <ul className="space-y-1">
              {messages.map((it) => (
                <Hit key={`${it.conversation.id} ${it.seq}`} hit={it} activeId={activeId} />
              ))}
            </ul>
          </>
        )}
      </nav>
      {unavailable && (
        <div className={NOTE}>
          <p>{UNAVAILABLE}</p>
          <Button variant="soft" className="mt-2" onClick={retry}>
            Thử lại
          </Button>
        </div>
      )}
      {next && (
        <div ref={moreBox} className="mt-2 flex justify-center">
          <Button variant="soft" aria-disabled={more === 'loading'} onClick={search.loadMore}>
            {more === 'loading' && 'Đang tải…'}
            {more === 'failed' && 'Thử tải thêm lần nữa'}
            {more === 'idle' && 'Tải thêm'}
          </Button>
        </div>
      )}
    </div>
  )
}
