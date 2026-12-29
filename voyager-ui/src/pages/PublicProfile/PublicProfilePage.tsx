import { useCallback, useEffect, useState } from 'react'
import { Link, NavLink, useNavigate, useParams } from 'react-router'
import { MessageButton } from '@/components/chat/MessageButton'
import { HeroScene } from '@/components/common/HeroScene'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { BlockMenu } from '@/components/social/BlockMenu'
import { FollowButton } from '@/components/social/FollowButton'
import { FriendActions } from '@/components/social/FriendActions'
import { OnlineBadge } from '@/components/social/OnlineBadge'
import { PATHS, publicProfilePath } from '@/constants/paths'
import { INTERESTS, STYLES } from '@/constants/travel'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { useNotifications } from '@/hooks/useNotifications'
import { ConnectionList } from '@/pages/PublicProfile/ConnectionList'
import { FriendsPreview } from '@/pages/PublicProfile/FriendsPreview'
import { ProfilePosts } from '@/pages/PublicProfile/ProfilePosts'
import { ProfileReviews } from '@/pages/PublicProfile/ProfileReviews'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'
import type { ApiError, ConnectionKind, PeopleList, PublicProfile } from '@/types/api'
import { cn } from '@/utils/cn'

function Tags({ title, codes, names }: { title: string; codes: string[]; names: typeof STYLES }) {
  if (codes.length === 0) return null
  return (
    <div className="mt-4">
      <h3 className="text-sm font-semibold text-ink-2">{title}</h3>
      <ul className="mt-2 flex flex-wrap gap-2">
        {codes.map((code) => (
          <li key={code} className="rounded-full bg-pc px-3 py-1 text-sm text-primary">
            {names[code] ?? code}
          </li>
        ))}
      </ul>
    </div>
  )
}

function About({
  profile,
  friends,
  column,
}: {
  profile: PublicProfile
  friends?: PeopleList
  /** Nằm cạnh mục Bài viết thì xếp một cột. */
  column: boolean
}) {
  const styles = profile.styles ?? []
  const interests = profile.interests ?? []
  return (
    <div
      className={cn(
        'grid grid-cols-1 items-start gap-4',
        // Cạnh mục Bài viết: màn hẹp ẩn đi (đã có tab Giới thiệu), không để dưới danh sách dài.
        column ? 'max-md:hidden' : 'md:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]',
      )}
    >
      <div className="space-y-4">
        <section className="rounded-3xl bg-white p-5 shadow-card">
          <h2 className="font-display text-lg font-bold">Giới thiệu</h2>
          <p className="mt-2 wrap-anywhere whitespace-pre-line">
            {profile.bio || <span className="text-ink-2">Chưa có lời giới thiệu.</span>}
          </p>
          {profile.location && (
            <p className="mt-3 flex items-center gap-2">
              <span aria-hidden className="material-symbols-outlined text-ink-2">
                location_on
              </span>
              <span className="min-w-0 wrap-anywhere">
                Sống tại <strong>{profile.location}</strong>
              </span>
            </p>
          )}
        </section>
        <FriendsPreview username={profile.username} friends={friends} />
      </div>
      <section className="rounded-3xl bg-white p-5 shadow-card">
        <h2 className="font-display text-lg font-bold">Gu du lịch</h2>
        {styles.length + interests.length === 0 && (
          <p className="mt-2 text-ink-2">Chưa chia sẻ phong cách hay sở thích.</p>
        )}
        <Tags title="Phong cách du lịch" codes={styles} names={STYLES} />
        <Tags title="Sở thích" codes={interests} names={INTERESTS} />
      </section>
    </div>
  )
}

const TABS: { path: ConnectionKind; label: string }[] = [
  { path: 'friends', label: 'Bạn bè' },
  { path: 'followers', label: 'Người theo dõi' },
  { path: 'following', label: 'Đang theo dõi' },
]

export function PublicProfilePage() {
  const { username = '', tab } = useParams()
  const navigate = useNavigate()
  // Kết quả đi kèm tên đã hỏi, để không hiện nhầm người khi chuyển trang.
  const [answer, setAnswer] = useState<{
    asked: string
    profile?: PublicProfile
    status?: number
  }>()
  // Đổi quan hệ có thể mở hoặc đóng phần chi tiết, nên tải lại cả hồ sơ.
  const [version, setVersion] = useState(0)
  const { opened } = useNotifications()
  const current = answer?.asked === username ? answer : undefined
  const profile = current?.profile
  // Chỉ người xem được hồ sơ đầy đủ mới xem được danh sách.
  const openId = profile?.styles ? profile.userId : undefined
  const [friends, setFriends] = useState<PeopleList & { of: string }>()
  /** Người mà mục Bài viết trả 404: trang giữ như khi chưa có mục đó. */
  const [postsMissing, setPostsMissing] = useState<string>()
  /** Người mà mục Đánh giá trả 404. */
  const [reviewsHidden, setReviewsHidden] = useState<string>()
  const hideReviews = useCallback(() => setReviewsHidden(openId), [openId])
  useDocumentTitle(profile ? profile.displayName : 'Hồ sơ')

  useEffect(() => {
    let active = true
    userService.getByUsername(username).then(
      (found) => active && setAnswer({ asked: username, profile: found }),
      (error: ApiError) => active && setAnswer({ asked: username, status: error.status }),
    )
    return () => {
      active = false
    }
  }, [username, version, opened])

  useEffect(() => {
    if (!openId) return
    let active = true
    // Lỗi ở đây chỉ làm thiếu thẻ Bạn bè, phần còn lại vẫn dùng được.
    socialService.getConnections(openId, 'friends', 0).then(
      (found) => active && setFriends({ ...found, of: openId }),
      () => {},
    )
    return () => {
      active = false
    }
  }, [openId, version, opened])

  if (!current) return <p className="p-6 text-ink-2">Đang tải hồ sơ…</p>
  if (!profile) {
    return (
      <div className="p-6">
        <EmptyState icon="person_off" title="Không mở được hồ sơ">
          <p role="alert">
            {current.status === 404
              ? 'Không tìm thấy người dùng này.'
              : 'Không tải được hồ sơ. Vui lòng thử lại.'}
          </p>
          <Link to={PATHS.people} className="mt-3 inline-block font-semibold text-primary">
            Tìm người khác
          </Link>
        </EmptyState>
      </div>
    )
  }

  const shownFriends = friends?.of === openId ? friends : undefined
  const kind = TABS.find((it) => it.path === tab)?.path
  const reload = () => setVersion((it) => it + 1)
  const posts = postsMissing !== profile.userId
  const reviews = !!profile.styles && tab === 'reviews'
  const withPosts = posts && !(profile.styles && (kind || reviews || tab === 'about'))
  const limited = !profile.styles || (reviews && reviewsHidden === profile.userId)

  return (
    <>
      <div className="bg-white shadow-soft">
        <div className="mx-auto max-w-352">
          <div className="md:px-4">
            {/* Cao theo bề rộng để ảnh bìa không bị dẹt; không quá nửa cửa sổ. */}
            <div className="relative isolate aspect-[3/1] max-h-[45svh] min-h-36 w-full overflow-hidden bg-primary-dark md:rounded-b-3xl">
              <HeroScene band />
            </div>
          </div>
          <div className="flex flex-col items-center gap-3 px-4 pb-5 text-center md:flex-row md:items-end md:px-10 md:text-left">
            <OnlineBadge userId={profile.userId} size="size-7" className="-mt-14 md:-mt-10">
              <PersonAvatar person={profile} size={36} className="border-4 border-white text-5xl" />
            </OnlineBadge>
            <div className="max-w-full min-w-0 flex-1 md:pb-3">
              <h1 className="font-display text-3xl font-extrabold tracking-tight wrap-anywhere">
                {profile.displayName}
              </h1>
              <p className="font-semibold break-all text-ink-2">@{profile.username}</p>
              {!!shownFriends?.total && (
                <p className="text-sm text-ink-2">{shownFriends.total} người bạn</p>
              )}
            </div>
            <div className="md:pb-3">
              {profile.relationship === 'SELF' ? (
                <Link
                  to={PATHS.profile}
                  className="inline-flex h-10 items-center gap-2 rounded-full bg-canvas px-5 font-display text-sm font-semibold hover:bg-line"
                >
                  <span aria-hidden className="material-symbols-outlined">
                    edit
                  </span>
                  Sửa hồ sơ
                </Link>
              ) : (
                <div className="flex flex-wrap justify-center gap-2">
                  {profile.relationship === 'FRIENDS' && (
                    <MessageButton userId={profile.userId} name={profile.displayName} />
                  )}
                  <FriendActions person={profile} onChange={reload} />
                  {(profile.styles || profile.following) && (
                    <FollowButton
                      userId={profile.userId}
                      following={profile.following}
                      onChange={reload}
                    />
                  )}
                  <BlockMenu
                    userId={profile.userId}
                    displayName={profile.displayName}
                    onBlocked={() => void navigate(PATHS.blocked)}
                  />
                </div>
              )}
            </div>
          </div>
          {profile.styles && (
            <nav
              aria-label="Mục hồ sơ"
              className="mx-4 flex flex-wrap gap-1 border-t border-line md:mx-10"
            >
              {[
                ...(posts ? [{ path: undefined, label: 'Bài viết' }] : []),
                { path: posts ? 'about' : undefined, label: 'Giới thiệu' },
                { path: 'reviews', label: 'Đánh giá' },
                ...TABS,
              ].map(({ path, label }) => (
                <NavLink
                  key={label}
                  end
                  to={publicProfilePath(profile.username) + (path ? `/${path}` : '')}
                  className={({ isActive }) =>
                    cn(
                      'border-b-3 px-3 py-3 text-sm font-semibold',
                      isActive
                        ? 'border-primary text-primary'
                        : 'border-transparent text-ink-2 hover:text-primary',
                    )
                  }
                >
                  {label}
                </NavLink>
              ))}
            </nav>
          )}
        </div>
      </div>
      <div
        className={cn(
          'mx-auto max-w-352 p-4',
          // Từ màn vừa thì phần giới thiệu sang cột trái, mục Bài viết ở cột phải.
          withPosts &&
            'grid grid-cols-1 items-start gap-4 md:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]',
        )}
      >
        {profile.styles && kind && (
          <ConnectionList key={profile.userId + kind} userId={profile.userId} kind={kind} />
        )}
        {withPosts && profile.styles && (
          <div className="min-w-0 md:order-2">
            <ProfilePosts
              key={`${profile.userId}:${profile.relationship}`}
              userId={profile.userId}
              relationship={profile.relationship}
              onMissing={setPostsMissing}
            />
          </div>
        )}
        {reviews && !limited && (
          <ProfileReviews
            key={`${profile.userId}:${profile.relationship}`}
            userId={profile.userId}
            name={profile.displayName}
            own={profile.relationship === 'SELF'}
            onHidden={hideReviews}
          />
        )}
        {profile.styles && !kind && !reviews && (
          <About profile={profile} friends={shownFriends} column={withPosts} />
        )}
        {limited && (
          <section className="flex items-center gap-4 rounded-3xl bg-white p-5 shadow-card">
            <span
              aria-hidden
              className="grid size-12 shrink-0 place-items-center rounded-full bg-pc text-primary"
            >
              <span className="material-symbols-outlined">lock</span>
            </span>
            <div className="min-w-0 wrap-anywhere">
              <h2 className="font-display font-bold">
                {profile.displayName} giới hạn ai xem được hồ sơ
              </h2>
              <p className="text-ink-2">Bạn chỉ thấy tên, @username và ảnh đại diện.</p>
            </div>
          </section>
        )}
        {withPosts && !profile.styles && (
          <div className="min-w-0">
            <ProfilePosts
              key={`${profile.userId}:${profile.relationship}`}
              userId={profile.userId}
              relationship={profile.relationship}
              onMissing={setPostsMissing}
            />
          </div>
        )}
      </div>
    </>
  )
}
