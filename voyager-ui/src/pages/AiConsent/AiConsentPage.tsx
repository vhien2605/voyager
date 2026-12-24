import { useEffect, useState } from 'react'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'

const GROUPS = {
  profile: ['Hồ sơ cơ bản', 'Tên hiển thị, giới thiệu, nơi ở, ngôn ngữ, đơn vị tiền tệ'],
  interests: ['Sở thích', 'Phong cách du lịch và mối quan tâm'],
  budget: ['Ngân sách', 'Mức chi mỗi chuyến'],
  activity: ['Lịch sử hoạt động', 'Loại và thời điểm của 20 hoạt động gần nhất'],
}

export function AiConsentPage() {
  useDocumentTitle('Quyền dữ liệu cho AI')
  const [consents, setConsents] = useState<Record<string, boolean>>()
  const [error, setError] = useState('')

  useEffect(() => {
    userService
      .getMe()
      .then((profile) => setConsents(profile.consents))
      .catch(() => setError('Không tải được quyền dữ liệu. Vui lòng thử lại.'))
  }, [])

  const change = async (group: string, enabled: boolean) => {
    setError('')
    try {
      setConsents(await userService.putConsent(group, enabled))
    } catch {
      setError('Chưa lưu được. Vui lòng thử lại.')
    }
  }

  return (
    <section className="mx-auto max-w-2xl rounded-3xl bg-white p-6 shadow-card">
      <h1 className="font-display text-3xl font-extrabold tracking-tight">Quyền dữ liệu cho AI</h1>
      <p className="mt-2 text-sm text-ink-2">
        Trợ lý AI chỉ đọc được nhóm đang bật. Email, số điện thoại và ngày sinh không bao giờ được
        chia sẻ.
      </p>
      {error && (
        <p role="alert" className="mt-3 text-sm text-danger">
          {error}
        </p>
      )}
      {consents && (
        <ul className="mt-4 space-y-2">
          {Object.entries(GROUPS).map(([group, [title, detail]]) => (
            <li key={group}>
              <label className="flex cursor-pointer items-center justify-between gap-4 rounded-2xl border border-line px-4 py-3 has-checked:border-primary has-checked:bg-pc">
                <span>
                  <span className="block text-sm font-semibold">{title}</span>
                  <span className="block text-xs text-ink-2">{detail}</span>
                </span>
                <input
                  type="checkbox"
                  className="size-5 shrink-0 accent-primary"
                  checked={consents[group] ?? false}
                  onChange={(event) => void change(group, event.target.checked)}
                />
              </label>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
