import { Link } from 'react-router'
import { PostList } from '@/components/post/PostList'
import { EmptyState } from '@/components/social/EmptyState'
import { TrendingTags } from '@/components/social/TrendingTags'
import { PATHS } from '@/constants/paths'
import { FeedContacts } from '@/pages/HomePage/FeedContacts'
import { FeedMenu } from '@/pages/HomePage/FeedMenu'
import { InviteCard } from '@/pages/HomePage/InviteCard'
import { feedService } from '@/services/feedService'

const SIDE = 'sticky top-20 hidden max-h-[calc(100svh-6rem)] min-w-0 self-start overflow-y-auto p-1'

/** Bảng tin: menu trái, cột đọc ở giữa, bạn bè bên phải; màn hẹp còn một cột. */
export function FeedHome() {
  return (
    <div className="grid grid-cols-1 gap-4 p-4 lg:grid-cols-[16rem_minmax(0,1fr)] xl:grid-cols-[18rem_minmax(0,1fr)_18rem]">
      <aside className={`${SIDE} lg:block`}>
        <FeedMenu />
      </aside>
      <div className="mx-auto w-full max-w-160 min-w-0">
        <h1 className="sr-only">Bảng tin</h1>
        <PostList
          name="feed"
          load={feedService.feed}
          composer
          notice={(reload) => (
            <>
              <Link
                to={PATHS.preferences}
                className="-my-2 flex items-center gap-1 self-end rounded-full px-3 py-1 text-sm font-semibold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
              >
                <span aria-hidden className="material-symbols-outlined !text-lg">
                  tune
                </span>
                Cá nhân hoá bảng tin
              </Link>
              <InviteCard onSaved={reload} />
            </>
          )}
          empty={
            <EmptyState icon="travel_explore" title="Chưa có bài viết nào">
              <p>
                Đây là nơi bạn và mọi người kể về chuyến đi của mình. Hãy viết bài đầu tiên ở ô phía
                trên.
              </p>
            </EmptyState>
          }
        />
      </div>
      <aside className={`${SIDE} space-y-4 xl:block`}>
        <TrendingTags />
        <FeedContacts />
      </aside>
    </div>
  )
}
