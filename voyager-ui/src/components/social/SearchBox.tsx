import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { Link, useLocation, useNavigate, useNavigationType } from 'react-router'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { SearchProblem } from '@/components/social/SearchProblem'
import {
  hashtagPath,
  PATHS,
  publicProfilePath,
  searchPath,
  type SearchTab,
} from '@/constants/paths'
import { searchService, type PastSearch } from '@/services/searchService'
import type { ApiError } from '@/types/api'
import { cn } from '@/utils/cn'
import { noneIfRefused, searchable, searchFailure, termOf } from '@/utils/searchable'

const DELAY_MS = 300

const askPeople = (term: string) =>
  searchService.people(term, 0, 5).then((found) => found.items, noneIfRefused)
const askTags = (term: string) =>
  searchService.hashtags(term.replace(/^@/, ''), 3).catch(noneIfRefused)

/** Gợi ý cho đúng từ đang gõ, 300 ms sau phím cuối; câu trả lời của từ cũ không được hiện. */
function useSuggestions<T>(term: string, ask: (term: string) => Promise<T[]>) {
  const [attempt, setAttempt] = useState(0)
  const [answer, setAnswer] = useState<{
    term: string
    attempt: number
    items?: T[]
    error?: ApiError
  }>()

  useEffect(() => {
    if (!term) return
    let active = true
    const timer = setTimeout(() => {
      ask(term).then(
        (items) => active && setAnswer({ term, attempt, items }),
        (error: ApiError) => active && setAnswer({ term, attempt, error }),
      )
    }, DELAY_MS)
    return () => {
      active = false
      clearTimeout(timer)
    }
  }, [term, attempt, ask])

  const current = answer?.term === term && answer.attempt === attempt ? answer : undefined
  return { ...current, retry: () => setAttempt((it) => it + 1) }
}

const OPTION = 'flex min-w-0 cursor-pointer items-center gap-3 rounded-xl p-2 hover:bg-canvas'

/**
 * Ô tìm người, bài viết, hashtag: chưa gõ thì hiện lịch sử, đang gõ thì gợi ý, Enter ra kết quả.
 * `page`: ô lớn trong trang tìm kiếm, có nút Tìm và ở lại tab đang mở.
 */
export function SearchBox({
  className,
  page,
}: {
  className: string
  page?: { tab: SearchTab; placeholder: string }
}) {
  const { pathname, hash, key, state } = useLocation()
  const navigate = useNavigate()
  const arrived = useNavigationType()
  const id = useId()
  const input = useRef<HTMLInputElement>(null)
  const asked = pathname === PATHS.search ? (new URLSearchParams(hash.slice(1)).get('q') ?? '') : ''
  const [text, setText] = useState(asked)
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(-1)
  const [short, setShort] = useState(false)
  const [history, setHistory] = useState<PastSearch[]>()
  const [historyProblem, setHistoryProblem] = useState<string>()

  // Sang địa chỉ khác (Back, Enter, bấm gợi ý): ô chữ theo địa chỉ và bảng gợi ý đóng lại.
  // Kèm cả hash: sửa từ khoá ngay trên thanh địa chỉ thì `key` không đổi.
  const address = key + hash
  const [seen, setSeen] = useState(address)
  if (seen !== address) {
    setSeen(address)
    setText(asked)
    setOpen(false)
    setActive(-1)
    setShort(false)
  }

  const empty = !text.trim()
  const showHistory = open && empty
  const term = open && searchable(termOf(text)) ? termOf(text) : ''
  const people = useSuggestions(term, askPeople)
  const tags = useSuggestions(term, askTags)

  // Đọc lại mỗi lần mở, để thấy cả từ đã tìm trên máy khác.
  useEffect(() => {
    if (!showHistory) return
    let current = true
    searchService.history().then(
      (items) => {
        if (!current) return
        setHistory(items)
        setHistoryProblem(undefined)
      },
      () => current && setHistoryProblem('Chưa tải được lịch sử tìm.'),
    )
    return () => {
      current = false
    }
  }, [showHistory])

  // Trang tìm chưa có từ khoá, hoặc vừa Enter ở ô trên thanh đầu trang: con trỏ nằm sẵn trong ô.
  // Mở kết quả từ một liên kết hay bằng Back thì không, để màn hẹp khỏi bật bàn phím.
  const typed = arrived === 'PUSH' && !!(state as { typed?: boolean } | null)?.typed
  const ready = !!page && (!asked || typed)
  const quiet = useRef(false)
  useEffect(() => {
    if (!ready) return
    quiet.current = true
    input.current?.focus({ preventScroll: true })
    quiet.current = false
  }, [ready])

  const search = (word: string) => {
    setOpen(false)
    setText(word)
    const tab = word.startsWith('#') ? 'tags' : (page?.tab ?? 'all')
    void navigate(searchPath(word, tab), { state: { typed: true } })
    // Không ghi được lịch sử thì việc tìm vẫn chạy.
    searchService.remember(word).catch(() => {})
  }

  const rows = showHistory ? (history ?? []) : []
  const foundPeople = term ? (people.items ?? []) : []
  const foundTags = term ? (tags.items ?? []) : []
  const choices = showHistory
    ? rows.map((it) => () => search(it.text))
    : [
        ...foundPeople.map((it) => () => void navigate(publicProfilePath(it.username))),
        ...foundTags.map((it) => () => void navigate(hashtagPath(it.tag))),
      ]
  const option = (index: number) => `${id}-${index}`
  const popup = `${id}-popup`
  const searching = !!term && !(people.items || people.error) && !(tags.items || tags.error)

  const move = (event: KeyboardEvent<HTMLInputElement>) => {
    // Đang ghép chữ tiếng Việt: phím thuộc về bộ gõ.
    if (event.nativeEvent.isComposing) return
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      if (!open) return setOpen(true)
      const count = choices.length
      if (!count) return
      const down = event.key === 'ArrowDown'
      setActive((it) => (down ? (it + 1) % count : it <= 0 ? count - 1 : it - 1))
    } else if (event.key === 'Enter' && open && choices[active]) {
      event.preventDefault()
      setOpen(false)
      choices[active]()
    }
  }

  const close = () => {
    setOpen(false)
    setActive(-1)
  }

  // Nút vừa bấm sẽ biến mất, nên con trỏ về lại ô chữ.
  const remove = async (run: () => Promise<void>, rest: PastSearch[]) => {
    input.current?.focus()
    setActive(-1)
    try {
      await run()
      setHistory(rest)
      setHistoryProblem(undefined)
    } catch {
      setHistoryProblem('Chưa xoá được. Vui lòng thử lại.')
    }
  }

  return (
    <form
      role="search"
      onSubmit={(event) => {
        event.preventDefault()
        const word = text.trim()
        if (searchable(termOf(word))) return search(word)
        setOpen(true)
        setShort(!!word)
      }}
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) close()
      }}
      onKeyDown={(event) => {
        if (event.key !== 'Escape' || !open) return
        // Ô kiểu search tự xoá chữ khi bấm Escape.
        event.preventDefault()
        input.current?.focus()
        close()
      }}
      className={cn(
        'relative items-center gap-2 rounded-full focus-within:shadow-focus',
        page ? 'h-14 pr-2 pl-5' : 'h-10 px-3',
        className,
      )}
    >
      <span aria-hidden className="material-symbols-outlined text-ink-2">
        search
      </span>
      <input
        ref={input}
        type="search"
        role="combobox"
        aria-label="Tìm kiếm"
        aria-expanded={open && choices.length > 0}
        aria-haspopup={showHistory ? 'grid' : 'listbox'}
        aria-controls={open && choices.length > 0 ? popup : undefined}
        aria-activedescendant={open && choices[active] ? option(active) : undefined}
        aria-autocomplete="list"
        autoComplete="off"
        placeholder={page?.placeholder ?? 'Tìm trên Voyager'}
        maxLength={100}
        value={text}
        onFocus={() => !quiet.current && setOpen(true)}
        onClick={() => setOpen(true)}
        onKeyDown={move}
        onChange={({ target }) => {
          setText(target.value)
          setOpen(true)
          setActive(-1)
          setShort(false)
        }}
        className={cn('min-w-0 flex-1 bg-transparent outline-none', !page && 'text-sm')}
      />
      {page && (
        <button
          type="submit"
          className="h-10 shrink-0 cursor-pointer rounded-full bg-primary px-5 font-display text-sm font-semibold text-white focus-visible:shadow-focus focus-visible:outline-none"
        >
          Tìm
        </button>
      )}
      {open && (
        <div
          // Bấm vào bảng không lấy con trỏ khỏi ô chữ.
          onMouseDown={(event) => event.preventDefault()}
          className="absolute top-full left-0 z-50 mt-2 max-h-[70svh] w-full max-w-[calc(100vw-2rem)] overflow-y-auto rounded-2xl bg-white p-2 text-left shadow-card md:w-80"
        >
          {showHistory && (
            <>
              {historyProblem && (
                <p role="alert" className="p-2 text-sm text-danger">
                  {historyProblem}
                </p>
              )}
              {rows.length > 0 ? (
                <>
                  <div className="flex flex-wrap items-center justify-between gap-2 px-2">
                    <p className="font-display text-sm font-bold">Tìm kiếm gần đây</p>
                    <button
                      type="button"
                      onClick={() => void remove(searchService.forgetAll, [])}
                      className="cursor-pointer rounded-full px-2 py-1 text-sm font-semibold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
                    >
                      Xoá tất cả
                    </button>
                  </div>
                  <div role="grid" id={popup} aria-label="Tìm kiếm gần đây">
                    {rows.map((past, index) => (
                      <div role="row" key={past.id} className="flex items-center gap-1">
                        <div
                          role="gridcell"
                          id={option(index)}
                          aria-selected={index === active}
                          onClick={() => search(past.text)}
                          className={cn(OPTION, 'flex-1', index === active && 'bg-canvas')}
                        >
                          <span aria-hidden className="material-symbols-outlined text-ink-2">
                            history
                          </span>
                          <span className="min-w-0 truncate">{past.text}</span>
                        </div>
                        <div role="gridcell">
                          <button
                            type="button"
                            aria-label={`Xoá ${past.text}`}
                            onClick={() =>
                              void remove(
                                () => searchService.forget(past.id),
                                rows.filter((it) => it.id !== past.id),
                              )
                            }
                            className="grid size-8 cursor-pointer place-items-center rounded-full text-ink-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
                          >
                            <span aria-hidden className="material-symbols-outlined">
                              close
                            </span>
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                </>
              ) : (
                <p className="p-2 text-sm text-ink-2">Gõ tên, từ khoá hoặc hashtag để tìm.</p>
              )}
            </>
          )}
          {!empty && !term && (
            <p className={cn('p-2 text-sm', short ? 'text-danger' : 'text-ink-2')}>
              Gõ ít nhất 2 ký tự để tìm.
            </p>
          )}
          {term && (
            <>
              {searching && <p className="p-2 text-sm text-ink-2">Đang tìm…</p>}
              {choices.length > 0 && (
                <div role="listbox" id={popup} aria-label="Gợi ý">
                  {foundPeople.length > 0 && (
                    <div role="group" aria-label="Người">
                      {foundPeople.map((person, index) => (
                        <Link
                          key={person.userId}
                          to={publicProfilePath(person.username)}
                          role="option"
                          id={option(index)}
                          aria-selected={index === active}
                          tabIndex={-1}
                          onClick={close}
                          className={cn(OPTION, index === active && 'bg-canvas')}
                        >
                          <PersonAvatar person={person} size={8} />
                          <span className="min-w-0">
                            <span className="block truncate font-semibold">
                              {person.displayName}
                            </span>
                            <span className="block truncate text-sm text-ink-2">
                              @{person.username}
                            </span>
                          </span>
                        </Link>
                      ))}
                    </div>
                  )}
                  {foundTags.length > 0 && (
                    <div role="group" aria-label="Hashtag">
                      {foundTags.map(({ tag, people: count }, i) => {
                        const index = foundPeople.length + i
                        return (
                          <Link
                            key={tag}
                            to={hashtagPath(tag)}
                            role="option"
                            id={option(index)}
                            aria-selected={index === active}
                            tabIndex={-1}
                            onClick={close}
                            className={cn(OPTION, index === active && 'bg-canvas')}
                          >
                            <span
                              aria-hidden
                              className="grid size-8 shrink-0 place-items-center rounded-full bg-pc text-primary"
                            >
                              <span className="material-symbols-outlined">tag</span>
                            </span>
                            <span className="min-w-0">
                              <span className="block truncate font-semibold">#{tag}</span>
                              <span className="block text-sm text-ink-2">
                                {count} người đang nói tới
                              </span>
                            </span>
                          </Link>
                        )
                      })}
                    </div>
                  )}
                </div>
              )}
              {people.error && (
                <SearchProblem
                  message={searchFailure(people.error, 'Chưa gợi ý được người.')}
                  onRetry={people.retry}
                />
              )}
              {tags.error && (
                <SearchProblem
                  message={searchFailure(tags.error, 'Chưa gợi ý được hashtag.')}
                  onRetry={tags.retry}
                />
              )}
              <p className="p-2 text-sm text-ink-2">Nhấn Enter để xem mọi kết quả.</p>
            </>
          )}
        </div>
      )}
    </form>
  )
}
