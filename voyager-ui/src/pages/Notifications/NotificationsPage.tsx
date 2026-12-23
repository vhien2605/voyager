import { NotificationList } from '@/components/social/NotificationList'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'

export function NotificationsPage() {
  useDocumentTitle('Thông báo')
  return (
    <div className="mx-auto max-w-2xl p-4 md:p-6">
      <h1 className="sr-only">Thông báo</h1>
      <div className="rounded-3xl bg-white p-3 shadow-card md:p-5">
        <NotificationList />
      </div>
    </div>
  )
}
