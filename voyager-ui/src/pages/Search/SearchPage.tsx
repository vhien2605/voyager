import { useCallback, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { EmptyState } from '@/components/social/EmptyState'
import { SearchBox } from '@/components/social/SearchBox'
import { TrendingTags } from '@/components/social/TrendingTags'
import { searchPath, type SearchTab } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { PeopleResults } from '@/pages/People/PeopleResults'
import { PostResults } from '@/pages/Search/PostResults'
import { TagResults } from '@/pages/Search/TagResults'
import { cn } from '@/utils/cn'
import { searchable, termOf } from '@/utils/searchable'

const TABS: { id: SearchTab; label: string }[] = [
  { id: 'all', label: 'Tất cả' },
  { id: 'posts', label: 'Bài viết' },
  { id: 'people', label: 'Mọi người' },
  { id: 'tags', label: 'Hashtag' },
]

/** Tab Tất cả: người, hashtag, rồi bài viết; phần không có gì thì không hiện. */
function Everything({ q, term }: { q: string; term: string }) {
  const [none, setNone] = useState({ people: false, tags: false, posts: false })
  const noPeople = useCallback(() => setNone((it) => ({ ...it, people: true })), [])
  const noTags = useCallback(() => setNone((it) => ({ ...it, tags: true })), [])
  const noPosts = useCallback(() => setNone((it) => ({ ...it, posts: true })), [])

  return (
    <>
      <PeopleResults q={q} term={term} preview onEmpty={noPeople} />
      <TagResults q={q} term={term} preview onEmpty={noTags} />
      {!none.posts && (
        <section aria-label="Bài viết">
          <h2 className="mb-3 px-1 font-display text-lg font-bold">Bài viết</h2>
          <PostResults term={term} onEmpty={noPosts} />
        </section>
      )}
      {none.people && none.tags && none.posts && (
        <div role="status">
          <EmptyState icon="search_off" title="Không tìm thấy kết quả">
            Kiểm tra lại chính tả, hoặc thử ít từ hơn.
          </EmptyState>
        </div>
      )}
    </>
  )
}

/** Kết quả tìm; từ khoá và tab đọc từ phần sau dấu # nên Back, tải lại và gửi link giữ nguyên. */
export function SearchPage() {
  const { hash, key } = useLocation()
  const params = new URLSearchParams(hash.slice(1))
  const q = (params.get('q') ?? '').trim()
  const tab = TABS.find((it) => it.id === params.get('tab'))?.id ?? 'all'
  const term = termOf(q)
  useDocumentTitle('Tìm kiếm')
  const findingPeople = tab === 'people'

  return (
    <div className="mx-auto flex max-w-2xl flex-col gap-4 p-4">
      {/* Từ md trở lên ô tìm nằm trên thanh đầu trang. */}
      <SearchBox className="flex bg-white shadow-soft md:hidden" />
      <h1 className="font-display text-xl font-bold wrap-anywhere">
        {q ? `Kết quả cho “${q}”` : findingPeople ? 'Tìm người quen' : 'Tìm kiếm'}
      </h1>
      <nav
        aria-label="Loại kết quả"
        className="flex flex-wrap gap-1 rounded-3xl bg-white p-2 shadow-card"
      >
        {TABS.map(({ id, label }) => (
          <Link
            key={id}
            to={searchPath(q, id)}
            aria-current={id === tab ? 'page' : undefined}
            className={cn(
              'rounded-full px-4 py-2 font-display text-sm font-semibold focus-visible:shadow-focus focus-visible:outline-none',
              id === tab ? 'bg-primary text-white' : 'text-ink-2 hover:bg-canvas',
            )}
          >
            {label}
          </Link>
        ))}
      </nav>

      {!q ? (
        <>
          <EmptyState
            icon={findingPeople ? 'person_search' : 'travel_explore'}
            title={findingPeople ? 'Bạn muốn tìm ai?' : 'Bạn muốn tìm gì?'}
          >
            {findingPeople
              ? 'Gõ một phần tên, không cần dấu, hoặc vài ký tự đầu của @username. Không tìm được bằng email vì email luôn được giữ kín.'
              : 'Gõ tên người, vài từ trong bài viết hoặc hashtag rồi nhấn Enter.'}
          </EmptyState>
          {/* Màn rộng đã có hộp này ở cột phải của trang chủ. */}
          <div className="xl:hidden">
            <TrendingTags />
          </div>
        </>
      ) : !searchable(term) ? (
        <EmptyState icon="edit" title="Gõ ít nhất 2 ký tự để tìm.">
          Thêm vài ký tự rồi nhấn Enter.
        </EmptyState>
      ) : (
        // Mỗi địa chỉ một lượt hỏi mới: Enter lại cùng từ cũng hỏi lại, câu trả lời cũ bị bỏ.
        // Kèm cả hash: sửa từ khoá ngay trên thanh địa chỉ thì `key` không đổi.
        <div key={key + hash} className="flex flex-col gap-4">
          {tab === 'all' && <Everything q={q} term={term} />}
          {tab === 'posts' && <PostResults term={term} />}
          {tab === 'people' && <PeopleResults q={q} term={term} />}
          {tab === 'tags' && <TagResults q={q} term={term} />}
        </div>
      )}
    </div>
  )
}
