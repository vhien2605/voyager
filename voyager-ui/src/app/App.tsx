import { RouterProvider } from 'react-router/dom'
import { AuthProvider } from '@/contexts/AuthProvider'
import { NotificationsProvider } from '@/contexts/NotificationsProvider'
import { router } from '@/routes/router'

// Provider toàn cục (auth, query, theme...) bọc tại đây.
export function App() {
  return (
    <AuthProvider>
      <NotificationsProvider>
        <RouterProvider router={router} />
      </NotificationsProvider>
    </AuthProvider>
  )
}
