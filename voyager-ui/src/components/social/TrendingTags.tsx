import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { hashtagPath } from '@/constants/paths'
import { searchService, type FoundTag } from '@/services/searchService'

/** Hộp "Đang thịnh hành"; không lấy được hay không có thẻ nào thì không hiện gì. */
export function TrendingTags() {
  const [tags, setTags] = useState<FoundTag[]>([])

  useEffect(() => {
    let active = true
    searchService.trending().then(
      (found) => active && setTags(found),
      () => {},
    )
    return () => {
      active = false
    }
  }, [])

  if (tags.length === 0) return null

  return (
    <section aria-labelledby="trending" className="rounded-3xl bg-white p-3 shadow-card">
      <h2 id="trending" className="px-2 font-display font-bold text-ink-2">
        Đang thịnh hành
      </h2>
      <ul className="mt-1">
        {tags.map(({ tag, people }) => (
          <li key={tag}>
            <Link
              to={hashtagPath(tag)}
              className="block rounded-2xl p-2 hover:bg-canvas focus-visible:shadow-focus focus-visible:outline-none"
            >
              <span className="block font-semibold wrap-anywhere">
                <bdi>#{tag}</bdi>
              </span>
              <span className="block text-sm text-ink-2">{people} người đang nói tới</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
