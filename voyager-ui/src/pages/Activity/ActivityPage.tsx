import { useEffect, useState } from 'react'
import { Button } from '@/components/common/Button'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'
import type { ActivityList } from '@/types/api'

/** Ít dòng mỗi trang để cả trang nằm vừa cửa sổ. */
const SIZE = 10

const LABELS: Record<string, string> = {
  LOGIN: 'Đăng nhập',
  LOGOUT: 'Đăng xuất',
  PASSWORD_CHANGED: 'Đổi mật khẩu',
  PASSWORD_RESET: 'Đặt lại mật khẩu',
  PROFILE_UPDATED: 'Sửa hồ sơ',
  USERNAME_CHANGED: 'Đổi @username',
  VISIBILITY_CHANGED: 'Đổi mức riêng tư',
  PREFERENCE_UPDATED: 'Sửa sở thích và ngân sách',
  CONSENT_CHANGED: 'Đổi quyền dữ liệu cho AI',
  AVATAR_CHANGED: 'Đổi ảnh đại diện',
  ACCOUNT_LOCKED: 'Tài khoản bị khoá',
  ACCOUNT_UNLOCKED: 'Tài khoản được mở khoá',
  ROLE_GRANTED: 'Được cấp quyền',
  ROLE_REVOKED: 'Bị thu hồi quyền',
}

const when = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'short', timeStyle: 'short' })

export function ActivityPage() {
  useDocumentTitle('Lịch sử hoạt động')
  const [number, setNumber] = useState(0)
  const [list, setList] = useState<ActivityList>()
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    // Trang đã rời đi thì bỏ câu trả lời của nó.
    let active = true
    userService.getActivities(number, SIZE).then(
      (found) => {
        if (!active) return
        setList(found)
        setFailed(false)
      },
      () => active && setFailed(true),
    )
    return () => {
      active = false
    }
  }, [number])

  const last = list ? Math.max(Math.ceil(list.total / SIZE), 1) - 1 : 0

  return (
    <section className="mx-auto max-w-2xl rounded-3xl bg-white p-6 shadow-card">
      <h1 className="font-display text-2xl font-extrabold tracking-tight">Lịch sử hoạt động</h1>
      {failed && (
        <p role="alert" className="mt-3 text-sm text-danger">
          Không tải được lịch sử. Vui lòng thử lại.
        </p>
      )}
      {list && list.total === 0 && (
        <p className="mt-3 text-sm text-ink-2">Chưa có hoạt động nào.</p>
      )}
      {list && list.total > 0 && (
        <>
          <ul className="mt-3 divide-y divide-line">
            {list.items.map((item, index) => (
              <li
                key={`${item.occurredAt}-${index}`}
                className="flex flex-wrap items-baseline justify-between gap-x-4 py-1.5"
              >
                <span className="text-sm font-semibold">{LABELS[item.type] ?? item.type}</span>
                <time dateTime={item.occurredAt} className="text-xs text-ink-2">
                  {when.format(new Date(item.occurredAt))}
                </time>
              </li>
            ))}
          </ul>
          <div className="mt-3 flex items-center justify-between gap-3">
            <Button variant="outline" disabled={number === 0} onClick={() => setNumber(number - 1)}>
              Trang trước
            </Button>
            <span className="text-sm text-ink-2">
              {number + 1}/{last + 1}
            </span>
            <Button
              variant="outline"
              disabled={number >= last}
              onClick={() => setNumber(number + 1)}
            >
              Trang sau
            </Button>
          </div>
        </>
      )}
    </section>
  )
}
