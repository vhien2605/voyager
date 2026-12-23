import { createBrowserRouter } from 'react-router'
import { MainLayout } from '@/components/layout/MainLayout'
import { CommunityLayout } from '@/components/social/CommunityLayout'
import { PATHS } from '@/constants/paths'
import { AuthCallbackPage } from '@/pages/AuthCallback/AuthCallbackPage'
import { ActivityPage } from '@/pages/Activity/ActivityPage'
import { AdminUsersPage } from '@/pages/AdminUsers/AdminUsersPage'
import { AiConsentPage } from '@/pages/AiConsent/AiConsentPage'
import { RequestsPage } from '@/pages/Friends/RequestsPage'
import { PeoplePage } from '@/pages/People/PeoplePage'
import { PreferencesPage } from '@/pages/Preferences/PreferencesPage'
import { ProfilePage } from '@/pages/Profile/ProfilePage'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { RequireAuth } from '@/routes/RequireAuth'
import { HomePage } from '@/pages/HomePage/HomePage'
import { NotFoundPage } from '@/pages/NotFoundPage/NotFoundPage'

export const router = createBrowserRouter([
  {
    element: <MainLayout />,
    children: [
      { path: PATHS.home, element: <HomePage /> },
      { path: PATHS.authCallback, element: <AuthCallbackPage /> },
      {
        element: <RequireAuth />,
        children: [
          { path: PATHS.profile, element: <ProfilePage /> },
          { path: PATHS.preferences, element: <PreferencesPage /> },
          { path: PATHS.aiConsent, element: <AiConsentPage /> },
          { path: PATHS.activity, element: <ActivityPage /> },
          {
            element: <CommunityLayout />,
            children: [
              { path: PATHS.friends, element: <RequestsPage key="in" direction="INCOMING" /> },
              {
                path: PATHS.sentRequests,
                element: <RequestsPage key="out" direction="OUTGOING" />,
              },
              { path: PATHS.people, element: <PeoplePage /> },
            ],
          },
          { path: PATHS.publicProfile, element: <PublicProfilePage /> },
          { path: PATHS.adminUsers, element: <AdminUsersPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
