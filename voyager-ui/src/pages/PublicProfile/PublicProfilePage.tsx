import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { HeroScene } from '@/components/common/HeroScene'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { PATHS } from '@/constants/paths'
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
      <section className="mx-auto max-w-3xl rounded-3xl bg-pc p-10 text-center">
        <span aria-hidden className="material-symbols-outlined text-primary">
          person_search
        </span>
        <p role="alert" className="mt-2 font-display text-lg font-bold">
          {current.status === 404
            ? 'Không tìm thấy người dùng này.'
            : 'Không tải được hồ sơ. Vui lòng thử lại.'}
        </p>
        <Link to={PATHS.people} className="mt-3 inline-block font-semibold text-primary">
          Tìm người khác
        </Link>
      </section>
    )
  }

  const shared = profile.bio || profile.styles?.length || profile.interests?.length
  const note = !profile.styles
    ? 'Người này giới hạn ai xem được phần còn lại của hồ sơ.'
    : !shared && 'Chưa chia sẻ lời giới thiệu, phong cách hay sở thích.'

  return (
    <section className="mx-auto max-w-3xl overflow-hidden rounded-3xl bg-white shadow-card">
      <div className="relative isolate h-40 bg-primary-dark">
        <HeroScene band />
      </div>
      <div className="p-6 pt-0">
        <PersonAvatar
          person={profile}
          className="relative -mt-12 size-24 border-4 border-white text-3xl"
        />
        <h1 className="mt-3 font-display text-2xl font-extrabold tracking-tight break-words">
          {profile.displayName}
        </h1>
        <p className="text-sm font-semibold break-all text-primary">@{profile.username}</p>
        {profile.location && <p className="text-sm text-ink-2">{profile.location}</p>}
        <div className="mt-5 space-y-4">
          {profile.bio && <p className="break-words whitespace-pre-line">{profile.bio}</p>}
          <Tags title="Phong cách du lịch" codes={profile.styles ?? []} names={STYLES} />
          <Tags title="Sở thích" codes={profile.interests ?? []} names={INTERESTS} />
          {note && (
            <p className="flex items-center gap-3 rounded-2xl bg-pc p-4 text-ink-2">
              <span aria-hidden className="material-symbols-outlined text-primary">
                {profile.styles ? 'luggage' : 'lock'}
              </span>
              {note}
            </p>
          )}
        </div>
      </div>
    </section>
  )
}
