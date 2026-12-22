import { Link, Outlet } from 'react-router'
import { PATHS } from '@/constants/paths'

export function MainLayout() {
  return (
    <div className="layout">
      <header className="layout__header">
        <Link to={PATHS.home}>Voyager</Link>
      </header>
      <main className="layout__content">
        <Outlet />
      </main>
    </div>
  )
}
