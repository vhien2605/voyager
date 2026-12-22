import { RouterProvider } from 'react-router/dom'
import { AuthProvider } from '@/contexts/AuthProvider'
import { router } from '@/routes/router'

// Provider toàn cục (auth, query, theme...) bọc tại đây.
export function App() {
  return (
    <AuthProvider>
      <RouterProvider router={router} />
    </AuthProvider>
  )
}
