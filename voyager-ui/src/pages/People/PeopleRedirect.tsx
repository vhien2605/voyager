import { Navigate, useLocation } from 'react-router'
import { searchPath } from '@/constants/paths'

/** Địa chỉ trang tìm người cũ (`/people?q=…`) dẫn tới tab Mọi người. */
export function PeopleRedirect() {
  const q = new URLSearchParams(useLocation().search).get('q') ?? ''
  return <Navigate replace to={searchPath(q, 'people')} />
}
