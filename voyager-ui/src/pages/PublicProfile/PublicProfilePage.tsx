import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { HeroScene } from '@/components/common/HeroScene'
import { PersonAvatar } from '@/components/common/PersonAvatar'
import { EmptyState } from '@/components/social/EmptyState'
import { FriendActions } from '@/components/social/FriendActions'
import { PATHS } from '@/constants/paths'
import { INTERESTS, STYLES } from '@/constants/travel'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { userService } from '@/services/userService'
import type { ApiError, PublicProfile } from '@/types/api'

function Tags({ title, codes, names }: { title: string; codes: string[]; names: typeof STYLES }) {
  if (codes.length === 0) return null
  return (
    <div className="mt-4">
      <h3 className="text-sm font-semibold text-ink-2">{title}</h3>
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

function Details({ profile }: { profile: PublicProfile }) {
  const styles = profile.styles ?? []
  const interests = profile.interests ?? []
  return (
    <div className="grid items-start gap-4 md:grid-cols-[2fr_3fr]">
      <section className="rounded-3xl bg-white p-5 shadow-card">
        <h2 className="font-display text-lg font-bold">Giới thiệu</h2>
        <p className="mt-2 break-words whitespace-pre-line">
          {profile.bio || <span className="text-ink-2">Chưa có lời giới thiệu.</span>}
        </p>
        {profile.location && (
          <p className="mt-3 flex items-center gap-2">
            <span aria-hidden className="material-symbols-outlined text-ink-2">
              location_on
            </span>
            <span>
              Sống tại <strong>{profile.location}</strong>
            </span>
          </p>
        )}
      </section>
      <section className="rounded-3xl bg-white p-5 shadow-card">
        <h2 className="font-display text-lg font-bold">Gu du lịch</h2>
        {styles.length + interests.length === 0 && (
          <p className="mt-2 text-ink-2">Chưa chia sẻ phong cách hay sở thích.</p>
        )}
        <Tags title="Phong cách du lịch" codes={styles} names={STYLES} />
        <Tags title="Sở thích" codes={interests} names={INTERESTS} />
      </section>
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
  // Đổi quan hệ có thể mở hoặc đóng phần chi tiết, nên tải lại cả hồ sơ.
  const [version, setVersion] = useState(0)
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
  }, [username, version])

  if (!current) return <p className="p-6 text-ink-2">Đang tải hồ sơ…</p>
  if (!profile) {
    return (
      <div className="p-6">
        <EmptyState icon="person_off" title="Không mở được hồ sơ">
          <p role="alert">
            {current.status === 404
              ? 'Không tìm thấy người dùng này.'
              : 'Không tải được hồ sơ. Vui lòng thử lại.'}
          </p>
          <Link to={PATHS.people} className="mt-3 inline-block font-semibold text-primary">
            Tìm người khác
          </Link>
        </EmptyState>
      </div>
    )
  }

  return (
    <>
      <div className="bg-white shadow-soft">
        <div className="mx-auto max-w-5xl">
          <div className="relative isolate h-[clamp(9rem,26vh,20rem)] overflow-hidden bg-primary-dark md:mx-4 md:rounded-b-3xl">
            <HeroScene band />
          </div>
          <div className="flex flex-col items-center gap-3 px-4 pb-5 text-center md:flex-row md:items-end md:px-10 md:text-left">
            <PersonAvatar
              person={profile}
              className="relative -mt-14 size-36 border-4 border-white text-5xl md:-mt-10"
            />
            <div className="min-w-0 flex-1 md:pb-3">
              <h1 className="font-display text-3xl font-extrabold tracking-tight break-words">
                {profile.displayName}
              </h1>
              <p className="font-semibold break-all text-ink-2">@{profile.username}</p>
            </div>
            <div className="md:pb-3">
              {profile.relationship === 'SELF' ? (
                <Link
                  to={PATHS.profile}
                  className="inline-flex h-10 items-center gap-2 rounded-full bg-canvas px-5 font-display text-sm font-semibold hover:bg-line"
                >
                  <span aria-hidden className="material-symbols-outlined">
                    edit
                  </span>
                  Sửa hồ sơ
                </Link>
              ) : (
                <FriendActions person={profile} onChange={() => setVersion((it) => it + 1)} />
              )}
            </div>
          </div>
        </div>
      </div>
      <div className="mx-auto max-w-5xl p-4">
        {profile.styles ? (
          <Details profile={profile} />
        ) : (
          <section className="flex items-center gap-4 rounded-3xl bg-white p-5 shadow-card">
            <span
              aria-hidden
              className="grid size-12 shrink-0 place-items-center rounded-full bg-pc text-primary"
            >
              <span className="material-symbols-outlined">lock</span>
            </span>
            <div>
              <h2 className="font-display font-bold">
                {profile.displayName} giới hạn ai xem được hồ sơ
              </h2>
              <p className="text-ink-2">Bạn chỉ thấy tên, @username và ảnh đại diện.</p>
            </div>
          </section>
        )}
      </div>
    </>
  )
}
