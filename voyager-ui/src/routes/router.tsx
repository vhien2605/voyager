import { createBrowserRouter } from 'react-router'
import { MainLayout } from '@/components/layout/MainLayout'
import { CommunityLayout } from '@/components/social/CommunityLayout'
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
import { TripDetailPage } from '@/pages/TripDetail/TripDetailPage'
import { TripsPage } from '@/pages/Trips/TripsPage'
import { RequireAuth } from '@/routes/RequireAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { NotFoundPage } from '@/pages/NotFoundPage/NotFoundPage'

export const router = createBrowserRouter([
  {
    element: <MainLayout />,
    children: [
      { path: PATHS.home, element: <HomePage /> },
      { path: PATHS.authCallback, element: <AuthCallbackPage /> },
      // Công khai: khách chưa đăng nhập vẫn xem được (FR-013).
      { path: PATHS.explore, element: <ExplorePage /> },
      { path: PATHS.placeDetail, element: <PlaceDetailPage /> },
      {
        element: <RequireAuth />,
        children: [
          { path: PATHS.profile, element: <ProfilePage /> },
          { path: PATHS.preferences, element: <PreferencesPage /> },
          { path: PATHS.aiConsent, element: <AiConsentPage /> },
          { path: PATHS.activity, element: <ActivityPage /> },
          { path: PATHS.trips, element: <TripsPage /> },
          { path: PATHS.tripDetail, element: <TripDetailPage /> },
          {
            element: <CommunityLayout />,
            children: [
              { path: PATHS.friends, element: <PeopleGridPage key="in" source="INCOMING" /> },
              { path: PATHS.sentRequests, element: <PeopleGridPage key="out" source="OUTGOING" /> },
              { path: PATHS.allFriends, element: <PeopleGridPage key="all" source="friends" /> },
              { path: PATHS.followers, element: <PeopleGridPage key="fr" source="followers" /> },
              { path: PATHS.following, element: <PeopleGridPage key="fg" source="following" /> },
              { path: PATHS.blocked, element: <BlockedPage /> },
            ],
          },
          { path: PATHS.people, element: <PeopleRedirect /> },
          { path: PATHS.search, element: <SearchPage /> },
          { path: PATHS.messages, element: <MessagesPage /> },
          { path: PATHS.conversation, element: <MessagesPage /> },
          { path: PATHS.notifications, element: <NotificationsPage /> },
          { path: PATHS.post, element: <PostPage /> },
          { path: PATHS.hashtag, element: <HashtagPage /> },
          { path: PATHS.publicProfile, element: <PublicProfilePage /> },
          { path: `${PATHS.publicProfile}/:tab`, element: <PublicProfilePage /> },
          { path: PATHS.adminUsers, element: <AdminUsersPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
