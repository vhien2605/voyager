import { RouterProvider } from 'react-router/dom'
import { AuthProvider } from '@/contexts/AuthProvider'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { PresenceProvider } from '@/contexts/PresenceProvider'
import { router } from '@/routes/router'

// Provider toàn cục (auth, query, theme...) bọc tại đây.
export function App() {
  return (
    <AuthProvider>
      <PresenceProvider>
        <NotificationsProvider>
          <RouterProvider router={router} />
        </NotificationsProvider>
      </PresenceProvider>
    </AuthProvider>
  )
}
