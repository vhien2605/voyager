import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { Button } from '@/components/common/Button'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { FriendActions } from '@/components/social/FriendActions'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { SearchProblem } from '@/components/social/SearchProblem'
import { publicProfilePath, searchPath } from '@/constants/paths'
import { useAsk } from '@/hooks/useAsk'
import { searchService } from '@/services/searchService'
import type { ApiError, Relationship } from '@/types/api'
import { noneIfRefused, searchFailure } from '@/utils/searchable'

const FAILED = 'Chưa tìm được người. Vui lòng thử lại.'

/**
 * Người khớp `term`. Có `preview` (tab Tất cả): vài người kèm "Xem tất cả", không có ai thì không
 * hiện gì và gọi `onEmpty`. Đổi từ khoá thì nơi dùng đổi `key`.
 */
export function PeopleResults({
  q,
  term,
  preview,
  onEmpty,
}: {
  q: string
  term: string
  preview?: boolean
  onEmpty?: () => void
}) {
  const ask = useCallback(
    () =>
      (preview ? searchService.people(term, 0, 3) : searchService.people(term, 0)).then(
        (found) => ({ ...found, page: 0 }),
        (error: ApiError) => ({ items: noneIfRefused(error), hasNext: false, page: 0 }),
      ),
    [term, preview],
  )
  const { data, error, retry, change } = useAsk(ask)
  const [moreError, setMoreError] = useState<ApiError>()
  const none = data?.items.length === 0

  useEffect(() => {
    if (none) onEmpty?.()
  }, [none, onEmpty])

  const more = async () => {
    if (!data) return
    const asked = data.page
    try {
      const next = await searchService.people(term, asked + 1)
      setMoreError(undefined)
      // Bấm hai lần thì trang chỉ được nối một lần.
      change((shown) =>
        shown.page === asked
          ? { ...next, page: asked + 1, items: [...shown.items, ...next.items] }
          : shown,
      )
    } catch (failure) {
      setMoreError(failure as ApiError)
    }
  }

  const update = (userId: string, relationship: Relationship) =>
    change((shown) => ({
      ...shown,
      items: shown.items.map((it) => (it.userId === userId ? { ...it, relationship } : it)),
    }))

  if (none) {
    if (preview) return null
    return (
      <div role="status">
        <EmptyState icon="search_off" title="Không tìm thấy ai">
          Kiểm tra lại chính tả, hoặc gõ vài ký tự đầu của @username.
        </EmptyState>
      </div>
    )
  }

  return (
    <section aria-label="Mọi người" className="rounded-3xl bg-white p-4 shadow-card">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-lg font-bold">Mọi người</h2>
        {preview && (
          <Link to={searchPath(q, 'people')} className="text-sm font-semibold text-primary">
            Xem tất cả
          </Link>
        )}
      </div>
      {!data && !error && <p className="mt-2 text-ink-2">Đang tìm…</p>}
      {error && (
        <div className="mt-2">
          <SearchProblem message={searchFailure(error, FAILED)} onRetry={retry} />
        </div>
      )}
      {data && (
        <ul
          aria-label="Kết quả"
          className="mt-3 grid grid-cols-[repeat(auto-fill,minmax(min(100%,22rem),1fr))] gap-3"
        >
          {data.items.map((person) => (
            <li
              key={person.userId}
              className="flex min-w-0 flex-wrap items-center justify-between gap-3 rounded-2xl border border-line p-3"
            >
              <Link
                to={publicProfilePath(person.username)}
                className="group flex min-w-0 flex-[1_1_14rem] items-center gap-3"
              >
                <OnlineBadge userId={person.userId}>
                  <PersonAvatar person={person} size={15} className="text-xl" />
                </OnlineBadge>
                <span className="min-w-0">
                  <span className="block truncate font-display font-bold group-hover:underline">
                    {person.displayName}
                  </span>
                  <span className="block truncate text-sm text-ink-2">@{person.username}</span>
                </span>
              </Link>
              <FriendActions
                named
                person={person}
                onChange={(relationship) => update(person.userId, relationship)}
              />
            </li>
          ))}
        </ul>
      )}
      {moreError && (
        <p role="alert" className="mt-2 rounded-2xl bg-danger-c p-3 text-sm text-danger">
          {searchFailure(moreError, FAILED)}
        </p>
      )}
      {!preview && data?.hasNext && (
        <Button variant="outline" className="mt-3 w-full" onClick={() => void more()}>
          Xem thêm
        </Button>
      )}
    </section>
  )
}
