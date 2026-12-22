import { useDocumentTitle } from '@/hooks/useDocumentTitle'

export function HomePage() {
  useDocumentTitle('Trang chủ')
  return (
    <>
      <h1 className="font-display text-2xl font-bold">Voyager</h1>
      <p>Nền tảng du lịch AI-native.</p>
    </>
  )
}
