import { useDocumentTitle } from '@/hooks/useDocumentTitle'

export function HomePage() {
  useDocumentTitle('Trang chủ')
  return (
    <section className="rounded-[32px] bg-gradient-to-b from-sky-soft via-pc to-white px-6 py-24 text-center">
      <h1 className="font-display text-5xl font-extrabold tracking-tight">Voyager</h1>
      <p className="mt-4 text-lg text-ink-2">Nền tảng du lịch AI-native.</p>
    </section>
  )
}
