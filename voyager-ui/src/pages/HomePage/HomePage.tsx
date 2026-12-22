import { useDocumentTitle } from '@/hooks/useDocumentTitle'

export function HomePage() {
  useDocumentTitle('Trang chủ')
  return (
    <>
      <h1>Voyager</h1>
      <p>Nền tảng du lịch AI-native.</p>
    </>
  )
}
