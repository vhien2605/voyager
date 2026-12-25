import { useCallback, useEffect, useLayoutEffect, useRef, type KeyboardEvent } from 'react'
import { Link } from 'react-router'
import { ChatAvatar, GroupAvatar } from '@/components/chat/ChatAvatar'
import { Farewell } from '@/components/chat/Farewell'
import { SearchBar, SearchResults } from '@/components/chat/MessageSearch'
import { Button } from '@/components/common/Button'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { conversationPath } from '@/constants/paths'
import { useAuth } from '@/hooks/useAuth'
import { useChatSelector, useChatStore } from '@/hooks/useChatStore'
import { useMessageSearch, type SearchScope } from '@/hooks/useMessageSearch'
import type { ConversationSummary } from '@/types/api'
import { listTime, messageTime, personName, preview } from '@/utils/chat'
import { cn } from '@/utils/cn'

function Row({ row, active }: { row: ConversationSummary; active: boolean }) {
  const myId = useAuth().user?.profile.sub ?? ''
  const { peer, lastMessage, unread } = row
  const group = row.kind === 'GROUP'
  const store = useChatStore()
  const faces = useChatSelector((it) => (group ? it.faces(row.id) : undefined))
  useEffect(() => {
    if (group) store.askFaces(row.id)
  }, [store, group, row.id])
  const { prefix, text } = preview(lastMessage, group, myId, store.person)
  const avatar = group ? (
    <GroupAvatar people={faces?.filter((it) => it.userId !== myId)} />
  ) : (
    <ChatAvatar person={peer ?? undefined} size={10} />
  )
  return (
    <li>
      <Link
        to={conversationPath(row.id)}
        state={{ fromList: true }}
        aria-current={active ? 'page' : undefined}
        className={cn(
          'flex items-center gap-3 rounded-2xl p-2 focus-visible:shadow-[inset_0_0_0_2px_var(--color-primary)] focus-visible:outline-none',
          active ? 'bg-pc' : 'hover:bg-canvas',
        )}
      >
        {peer ? <OnlineBadge userId={peer.userId}>{avatar}</OnlineBadge> : avatar}
        <span className="min-w-0 flex-1">
          <span className="flex items-center gap-1">
            <bdi className={cn('truncate', unread ? 'font-bold' : 'font-semibold')}>
              {row.name ?? personName(peer ?? undefined)}
            </bdi>
            {row.muted && (
              <span
                role="img"
                aria-label="Đã tắt thông báo"
                title="Đã tắt thông báo"
                className="material-symbols-outlined shrink-0 text-ink-2"
              >
                notifications_off
              </span>
            )}
          </span>
          <span className={cn('flex gap-1 text-sm', unread ? 'font-bold text-ink' : 'text-ink-2')}>
            <span className="truncate">
              {prefix}
              <bdi>{text}</bdi>
            </span>
            <span className="shrink-0" title={messageTime(lastMessage.sentAt)}>
              · {listTime(lastMessage.sentAt)}
            </span>
          </span>
        </span>
        {unread && (
          <span className="size-2.5 shrink-0 rounded-full bg-primary">
            <span className="sr-only">Chưa đọc</span>
          </span>
        )}
      </Link>
    </li>
  )
}

/** Cột danh sách cuộc trò chuyện, mới nhất trước; kéo tới cuối thì tải thêm. */
export function ConversationList({
  activeId,
  className,
  gone,
  onCreate,
  scope,
  focusSearch,
  onWiden,
  onCloseSearch,
}: {
  activeId?: string
  className?: string
  /** Câu báo vừa ra khỏi một nhóm. */
  gone?: string
  onCreate: () => void
  /** Cuộc duy nhất đang được tìm; không có là tìm mọi cuộc. */
  scope?: SearchScope
  /** Đổi thì ô tìm nhận tiêu điểm. */
  focusSearch?: number
  onWiden: () => void
  /** Esc khi ô tìm đã trống. */
  onCloseSearch: () => void
}) {
  const search = useMessageSearch(scope?.id)
  const searching = search.results !== undefined
  const input = useRef<HTMLInputElement>(null)
  useEffect(() => {
    if (focusSearch) input.current?.focus()
  }, [focusSearch])
  /** Ô trống và thôi giới hạn trong một cuộc: danh sách trở lại. */
  const leaveSearch = () => {
    search.setText('')
    onWiden()
    input.current?.focus()
  }
  const escape = (event: KeyboardEvent) => {
    if (event.key !== 'Escape') return
    // Trình duyệt tự xoá ô `search` khi Esc: để một nơi quyết định.
    event.preventDefault()
    if (search.text || scope) leaveSearch()
    else onCloseSearch()
  }
  const store = useChatStore()
  const { rows, status, more } = useChatSelector((it) => it.list())
  const scroller = useRef<HTMLDivElement>(null)
  const end = useRef<HTMLDivElement | null>(null)
  // Hàm dọn của ref chạy khi nút còn trong trang: đang giữ tiêu điểm thì chuyển đi trước.
  const moreBox = useCallback((node: HTMLDivElement | null) => {
    end.current = node
    return () => {
      if (!node?.contains(document.activeElement)) return
      // Lúc này các dòng của trang mới chưa được chèn.
      const links = scroller.current?.querySelectorAll<HTMLElement>('nav a')
      links?.[links.length - 1]?.focus()
    }
  }, [])
  const errorBox = useCallback((node: HTMLDivElement | null) => {
    return () => {
      if (node?.contains(document.activeElement)) scroller.current?.focus()
    }
  }, [])
  const Heading = activeId ? 'h2' : 'h1'

  // Cả khi vừa hết tìm: trình duyệt có thể quên chỗ cuộn của phần tử bị ẩn.
  useLayoutEffect(() => {
    if (!searching) scroller.current!.scrollTop = store.listScroll()
  }, [store, searching])

  // Theo số dòng: danh sách ngắn hơn khung thì sau mỗi trang phải xét lại.
  useEffect(() => {
    if (more !== 'idle') return
    const observer = new IntersectionObserver(
      (entries) => entries.some((it) => it.isIntersecting) && store.loadMore(),
    )
    observer.observe(end.current!)
    return () => observer.disconnect()
  }, [store, more, rows.length])

  return (
    <section
      onKeyDown={escape}
      className={cn(
        'flex min-h-0 min-w-0 flex-col overflow-hidden bg-white shadow-card md:rounded-3xl',
        className,
      )}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line p-3">
        <Heading className="pl-1 font-display text-lg font-bold">Tin nhắn</Heading>
        <Button variant="soft" onClick={onCreate} className="whitespace-nowrap">
          <span aria-hidden className="mr-1 flex">
            <span className="material-symbols-outlined">group_add</span>
          </span>
          Tạo nhóm
        </Button>
      </div>
      <SearchBar
        search={search}
        scope={scope}
        inputRef={input}
        onClear={leaveSearch}
        onWiden={() => {
          onWiden()
          input.current?.focus()
        }}
      />
      {gone && <Farewell key={gone} text={gone} />}
      {searching && <SearchResults search={search} activeId={activeId} inputRef={input} />}
      <div
        ref={scroller}
        data-testid="conversations"
        hidden={searching}
        tabIndex={-1}
        onScroll={(event) => store.setListScroll(event.currentTarget.scrollTop)}
        className="relative min-h-0 flex-1 overflow-x-hidden overflow-y-auto p-2 focus-visible:shadow-[inset_0_0_0_2px_var(--color-primary)] focus-visible:outline-none"
      >
        {status === 'failed' && (
          <div
            ref={errorBox}
            role="alert"
            className="mb-2 rounded-2xl bg-danger-c p-3 text-sm text-danger"
          >
            <p>Chưa tải được danh sách. Kiểm tra mạng rồi thử lại.</p>
            <Button variant="outline" onClick={store.reload} className="mt-2">
              Thử lại
            </Button>
          </div>
        )}
        {status === 'loading' && <p className="p-2 text-ink-2">Đang tải…</p>}
        {status === 'ready' && rows.length === 0 && (
          <p className="p-2 text-ink-2">Chưa có tin nhắn nào.</p>
        )}
        <nav aria-label="Danh sách tin nhắn">
          <ul className="space-y-1">
            {rows.map((row) => (
              <Row key={row.id} row={row} active={row.id === activeId} />
            ))}
          </ul>
        </nav>
        {more !== 'none' && (
          <div ref={moreBox} className="mt-2 flex justify-center">
            <Button variant="soft" aria-disabled={more === 'loading'} onClick={store.loadMore}>
              {more === 'loading' && 'Đang tải…'}
              {more === 'failed' && 'Thử tải thêm lần nữa'}
              {more === 'idle' && 'Tải thêm'}
            </Button>
          </div>
        )}
      </div>
    </section>
  )
}
