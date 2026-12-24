import { useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Button } from '@/components/common/Button'
import { Field, inputClass } from '@/components/common/Field'
import { userService } from '@/services/userService'
import type { ApiError, ProfileUpdate, UserProfile } from '@/types/api'

const CURRENCIES = ['VND', 'USD', 'EUR', 'JPY', 'KRW', 'THB', 'SGD', 'CNY', 'GBP', 'AUD']
const LABELS: Record<string, string> = {
  displayName: 'Tên hiển thị',
  bio: 'Giới thiệu',
  location: 'Nơi ở',
  phone: 'Số điện thoại',
  birthDate: 'Ngày sinh',
  language: 'Ngôn ngữ',
  currency: 'Đơn vị tiền tệ',
}

function toForm(profile: UserProfile): ProfileUpdate {
  return {
    displayName: profile.displayName,
    bio: profile.bio ?? '',
    location: profile.location ?? '',
    phone: profile.phone ?? '',
    birthDate: profile.birthDate,
    language: profile.language,
    currency: profile.currency,
    // Phiên bản đi cùng nội dung trong form, không lấy bản mới hơn từ nơi khác.
    version: profile.version,
  }
}

export function ProfileForm({
  profile,
  onSaved,
  children,
}: {
  profile: UserProfile
  onSaved: (saved: UserProfile) => void
  children?: ReactNode
}) {
  const [form, setForm] = useState(() => toForm(profile))
  const [message, setMessage] = useState<{ ok: boolean; text: string }>()
  const [outdated, setOutdated] = useState(false)
  const [saving, setSaving] = useState(false)
  // Lượt gửi thứ hai mang phiên bản cũ, máy chủ sẽ báo xung đột với chính lượt đầu.
  const sending = useRef(false)

  const set = (name: keyof ProfileUpdate) => (event: { target: { value: string } }) =>
    setForm({ ...form, [name]: event.target.value })

  const save = async (event: FormEvent) => {
    event.preventDefault()
    if (sending.current) return
    sending.current = true
    setSaving(true)
    setMessage(undefined)
    try {
      const saved = await userService.updateMe({ ...form, birthDate: form.birthDate || null })
      setForm(toForm(saved))
      onSaved(saved)
      setMessage({ ok: true, text: 'Đã lưu hồ sơ.' })
    } catch (error) {
      const { code, field } = error as ApiError
      if (code === 'VERSION_CONFLICT') return setOutdated(true)
      setMessage({
        ok: false,
        text: field ? `${LABELS[field] ?? field} chưa hợp lệ.` : 'Chưa lưu được. Vui lòng thử lại.',
      })
    } finally {
      sending.current = false
      setSaving(false)
    }
  }

  const reload = async () => {
    try {
      const latest = await userService.getMe()
      setForm(toForm(latest))
      onSaved(latest)
      setOutdated(false)
    } catch {
      setMessage({ ok: false, text: 'Chưa tải được bản mới. Vui lòng thử lại.' })
    }
  }

  return (
    <form onSubmit={save} className="mt-4 space-y-3">
      <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,18rem),1fr))] gap-3">
        <Field label={LABELS.displayName}>
          <input
            className={inputClass}
            value={form.displayName}
            onChange={set('displayName')}
            maxLength={100}
            required
          />
        </Field>
        <Field label={LABELS.location}>
          <input
            className={inputClass}
            value={form.location ?? ''}
            onChange={set('location')}
            maxLength={200}
          />
        </Field>
      </div>
      <Field label={LABELS.bio}>
        <textarea
          className={inputClass}
          value={form.bio ?? ''}
          onChange={set('bio')}
          maxLength={500}
          rows={2}
        />
      </Field>
      <div className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,11rem),1fr))] gap-3">
        <Field label={LABELS.phone}>
          <input
            className={inputClass}
            value={form.phone ?? ''}
            onChange={set('phone')}
            placeholder="+84901234567"
          />
        </Field>
        <Field label={LABELS.birthDate}>
          <input
            type="date"
            className={inputClass}
            value={form.birthDate ?? ''}
            onChange={set('birthDate')}
          />
        </Field>
        <Field label={LABELS.language}>
          <select className={inputClass} value={form.language} onChange={set('language')}>
            <option value="vi">Tiếng Việt</option>
            <option value="en">English</option>
          </select>
        </Field>
        <Field label={LABELS.currency}>
          <select className={inputClass} value={form.currency} onChange={set('currency')}>
            {[...new Set([...CURRENCIES, profile.currency])].map((code) => (
              <option key={code}>{code}</option>
            ))}
          </select>
        </Field>
      </div>
      {message && (
        <p
          role={message.ok ? 'status' : 'alert'}
          className={message.ok ? 'text-sm text-primary' : 'text-sm text-danger'}
        >
          {message.text}
        </p>
      )}
      {outdated && (
        <p role="alert" className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-danger">
          Hồ sơ vừa được sửa ở nơi khác nên chưa lưu.
          <Button variant="outline" onClick={() => void reload()}>
            Tải bản mới
          </Button>
        </p>
      )}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Button type="submit" disabled={outdated} aria-disabled={saving}>
          Lưu hồ sơ
        </Button>
        {children}
      </div>
    </form>
  )
}
