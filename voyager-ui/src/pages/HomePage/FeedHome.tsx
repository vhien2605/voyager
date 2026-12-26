import { Link } from 'react-router'
import { PostList } from '@/components/post/PostList'
import { EmptyState } from '@/components/social/EmptyState'
import { PATHS } from '@/constants/paths'
import { InviteCard } from '@/pages/HomePage/InviteCard'
import { feedService } from '@/services/feedService'

/** Bảng tin: cột đọc ở giữa khung; menu trái và bạn bè bên phải do `SocialLayout` lo. */
export function FeedHome() {
  return (
    <div className="mx-auto w-full max-w-208 min-w-0">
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
  )
}
