import { RouterProvider } from 'react-router/dom'
import { router } from '@/routes/router'

// Provider toàn cục (auth, query, theme...) bọc tại đây.
export function App() {
  return <RouterProvider router={router} />
}
