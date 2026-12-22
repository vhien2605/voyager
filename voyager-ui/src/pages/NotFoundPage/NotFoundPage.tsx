import { Link } from 'react-router'
import { PATHS } from '@/constants/paths'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'

export function NotFoundPage() {
  useDocumentTitle('Không tìm thấy')
  return (
    <>
      <h1 className="font-display text-2xl font-bold">404</h1>
      <p>Trang không tồn tại.</p>
      <Link to={PATHS.home} className="font-semibold text-primary">
        Về trang chủ
      </Link>
    </>
  )
}
