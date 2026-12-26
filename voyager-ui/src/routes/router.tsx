import { createBrowserRouter } from 'react-router'
import { MainLayout } from '@/components/layout/MainLayout'
import { CommunityLayout } from '@/components/social/CommunityLayout'
import { SocialLayout } from '@/components/social/SocialLayout'
import { PATHS } from '@/constants/paths'
import { AuthCallbackPage } from '@/pages/AuthCallback/AuthCallbackPage'
import { ActivityPage } from '@/pages/Activity/ActivityPage'
import { AdminUsersPage } from '@/pages/AdminUsers/AdminUsersPage'
import { AiConsentPage } from '@/pages/AiConsent/AiConsentPage'
import { ExplorePage } from '@/pages/Explore/ExplorePage'
import { BlockedPage } from '@/pages/Friends/BlockedPage'
import { PeopleGridPage } from '@/pages/Friends/PeopleGridPage'
import { HashtagPage } from '@/pages/Hashtag/HashtagPage'
import { MessagesPage } from '@/pages/Messages/MessagesPage'
import { NotificationsPage } from '@/pages/Notifications/NotificationsPage'
import { PlaceDetailPage } from '@/pages/PlaceDetail/PlaceDetailPage'
import { PeopleRedirect } from '@/pages/People/PeopleRedirect'
import { PostPage } from '@/pages/Post/PostPage'
import { PreferencesPage } from '@/pages/Preferences/PreferencesPage'
import { ProfilePage } from '@/pages/Profile/ProfilePage'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { SearchPage } from '@/pages/Search/SearchPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { NotFoundPage } from '@/pages/NotFoundPage/NotFoundPage'

/** Cột nào của khung không dùng: xem `Columns` ở `SocialLayout`. */
const OWN_MENU = { left: false }
const OWN_COLUMNS = { left: false, right: false }
const WIDE = { right: false }

export const router = createBrowserRouter([
  {
    element: <MainLayout />,
    children: [
      // Công khai: khách chưa đăng nhập vẫn xem được (FR-013).
      { path: PATHS.explore, element: <ExplorePage /> },
      { path: PATHS.placeDetail, element: <PlaceDetailPage /> },
      {
        element: <SocialLayout />,
        children: [
          { path: PATHS.home, element: <HomePage /> },
          {
            element: <RequireAuth />,
            children: [
              { path: PATHS.profile, element: <ProfilePage /> },
              { path: PATHS.preferences, element: <PreferencesPage /> },
              { path: PATHS.aiConsent, element: <AiConsentPage /> },
              { path: PATHS.activity, element: <ActivityPage /> },
              {
                element: <CommunityLayout />,
                handle: OWN_COLUMNS,
                children: [
                  {
                    path: PATHS.friends,
                    element: <PeopleGridPage key="in" source="INCOMING" />,
                  },
                  {
                    path: PATHS.sentRequests,
                    element: <PeopleGridPage key="out" source="OUTGOING" />,
                  },
                  {
                    path: PATHS.allFriends,
                    element: <PeopleGridPage key="all" source="friends" />,
                  },
                  {
                    path: PATHS.followers,
                    element: <PeopleGridPage key="fr" source="followers" />,
                  },
                  {
                    path: PATHS.following,
                    element: <PeopleGridPage key="fg" source="following" />,
                  },
                  { path: PATHS.blocked, element: <BlockedPage /> },
                ],
              },
              { path: PATHS.people, element: <PeopleRedirect /> },
              { path: PATHS.search, element: <SearchPage />, handle: OWN_MENU },
              { path: PATHS.messages, element: <MessagesPage />, handle: OWN_COLUMNS },
              { path: PATHS.conversation, element: <MessagesPage />, handle: OWN_COLUMNS },
              { path: PATHS.notifications, element: <NotificationsPage /> },
              { path: PATHS.post, element: <PostPage /> },
              { path: PATHS.hashtag, element: <HashtagPage /> },
              { path: PATHS.publicProfile, element: <PublicProfilePage />, handle: WIDE },
              {
                path: `${PATHS.publicProfile}/:tab`,
                element: <PublicProfilePage />,
                handle: WIDE,
              },
              { path: PATHS.adminUsers, element: <AdminUsersPage />, handle: WIDE },
            ],
          },
        ],
      },
      { path: PATHS.authCallback, element: <AuthCallbackPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
