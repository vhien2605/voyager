import { useEffect, useState } from 'react'
import { useParams } from 'react-router'
import { INTERESTS, STYLES } from '@/constants/travel'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'
import type { ApiError, PublicProfile } from '@/types/api'

function Tags({ title, codes, names }: { title: string; codes: string[]; names: typeof STYLES }) {
  if (codes.length === 0) return null
  return (
    <div>
      <h2 className="text-xs font-semibold text-ink-2">{title}</h2>
      <ul className="mt-2 flex flex-wrap gap-2">
        {codes.map((code) => (
          <li key={code} className="rounded-full bg-pc px-3 py-1 text-sm text-primary">
            {names[code] ?? code}
          </li>
        ))}
      </ul>
    </div>
  )
}

export function PublicProfilePage() {
  const { username = '' } = useParams()
  // Kết quả đi kèm tên đã hỏi, để không hiện nhầm người khi chuyển trang.
  const [answer, setAnswer] = useState<{
    asked: string
    profile?: PublicProfile
    status?: number
  }>()
  const current = answer?.asked === username ? answer : undefined
  const profile = current?.profile
  useDocumentTitle(profile ? profile.displayName : 'Hồ sơ')

  useEffect(() => {
    let active = true
    userService.getByUsername(username).then(
      (found) => active && setAnswer({ asked: username, profile: found }),
      (error: ApiError) => active && setAnswer({ asked: username, status: error.status }),
    )
    return () => {
      active = false
    }
  }, [username])

  if (!current) return <p className="text-ink-2">Đang tải hồ sơ…</p>
  if (!profile) {
    return (
      <p role="alert" className="text-ink-2">
        {current.status === 404
          ? 'Không tìm thấy người dùng này.'
          : 'Không tải được hồ sơ. Vui lòng thử lại.'}
      </p>
    )
  }

  return (
    <section className="mx-auto max-w-3xl rounded-3xl bg-white p-6 shadow-card">
      <div className="flex flex-wrap items-center gap-4">
        <div className="grid size-20 shrink-0 place-items-center overflow-hidden rounded-full bg-pc font-display text-2xl font-bold text-primary shadow-soft">
          {profile.avatar.url128 ? (
            <img
              src={profile.avatar.url128}
              alt={`Ảnh của ${profile.displayName}`}
              className="size-full object-cover"
            />
          ) : (
            <span aria-hidden>{profile.displayName.trim().charAt(0).toUpperCase()}</span>
          )}
        </div>
        <div className="min-w-0 flex-1">
          <h1 className="font-display text-2xl font-extrabold tracking-tight break-words">
            {profile.displayName}
          </h1>
          <p className="text-sm font-semibold break-all text-primary">@{profile.username}</p>
          {profile.location && <p className="text-sm text-ink-2">{profile.location}</p>}
        </div>
      </div>
      {profile.styles ? (
        <div className="mt-5 space-y-4">
          {profile.bio && <p className="break-words whitespace-pre-line">{profile.bio}</p>}
          <Tags title="Phong cách du lịch" codes={profile.styles} names={STYLES} />
          <Tags title="Sở thích" codes={profile.interests ?? []} names={INTERESTS} />
        </div>
      ) : (
        <p className="mt-5 text-ink-2">Người này giới hạn ai xem được phần còn lại của hồ sơ.</p>
      )}
    </section>
  )
}
