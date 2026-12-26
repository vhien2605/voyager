import { useCallback, useEffect } from 'react'
import { Link } from 'react-router'
import { EmptyState } from '@/components/social/EmptyState'
import { SearchProblem } from '@/components/social/SearchProblem'
import { hashtagPath, searchPath } from '@/constants/paths'
import { useAsk } from '@/hooks/useAsk'
import { searchService } from '@/services/searchService'
import { noneIfRefused, searchFailure } from '@/utils/searchable'

/** Hashtag bắt đầu bằng `term`; `preview` như ở phần người. */
export function TagResults({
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
    () => searchService.hashtags(term.replace(/^@/, ''), preview ? 3 : 50).catch(noneIfRefused),
    [term, preview],
  )
  const { data, error, retry } = useAsk(ask)
  const none = data?.length === 0

  useEffect(() => {
    if (none) onEmpty?.()
  }, [none, onEmpty])

  if (none) {
    if (preview) return null
    return (
      <div role="status">
        <EmptyState icon="tag" title="Không tìm thấy hashtag">
          Thử vài chữ đầu của hashtag, viết liền và không cần dấu.
        </EmptyState>
      </div>
    )
  }

  return (
    <section aria-label="Hashtag" className="rounded-3xl bg-white p-4 shadow-card">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-display text-lg font-bold">Hashtag</h2>
        {preview && (
          <Link to={searchPath(q, 'tags')} className="text-sm font-semibold text-primary">
            Xem tất cả
          </Link>
        )}
      </div>
      {!data && !error && <p className="mt-2 text-ink-2">Đang tìm…</p>}
      {error && (
        <div className="mt-2">
          <SearchProblem
            message={searchFailure(error, 'Chưa tìm được hashtag. Vui lòng thử lại.')}
            onRetry={retry}
          />
        </div>
      )}
      <ul className="divide-y divide-line">
        {data?.map(({ tag, people }) => (
          <li key={tag}>
            <Link to={hashtagPath(tag)} className="group flex items-center gap-3 py-3">
              <span
                aria-hidden
                className="grid size-10 shrink-0 place-items-center rounded-full bg-pc text-primary"
              >
                <span className="material-symbols-outlined">tag</span>
              </span>
              <span className="min-w-0">
                <span className="block font-display font-bold wrap-anywhere group-hover:underline">
                  <bdi>#{tag}</bdi>
                </span>
                <span className="block text-sm text-ink-2">{people} người đang nói tới</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
