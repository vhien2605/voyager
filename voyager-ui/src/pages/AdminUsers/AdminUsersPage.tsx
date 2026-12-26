import { useEffect, useState, type FormEvent } from 'react'
import { Button } from '@/components/common/Button'
import { inputClass } from '@/components/common/Field'
import { useAuth } from '@/hooks/useAuth'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { adminService } from '@/services/adminService'
import type { Account, AccountList, ApiError, RoleLevel } from '@/types/api'
import { ROLE_LEVELS } from '@/utils/roles'

/** Ít dòng mỗi trang để cả trang nằm vừa cửa sổ. */
const SIZE = 5
const NAMES: Record<RoleLevel, string> = {
  USER: 'User',
  MODERATOR: 'Moderator',
  ADMIN: 'Admin',
  SUPER_ADMIN: 'Super admin',
}
const ASSIGNABLE: RoleLevel[] = ['MODERATOR', 'ADMIN']

const rank = (level: RoleLevel) => ROLE_LEVELS.indexOf(level)

const explain = (error: unknown) =>
  (error as ApiError).status === 403
    ? 'Bạn không đủ quyền cho thao tác này.'
    : 'Chưa thực hiện được. Vui lòng thử lại.'

export function AdminUsersPage() {
  useDocumentTitle('Quản trị tài khoản')
  const me = useAuth().user?.profile.sub
  const myLevel = useRoleLevel()
  const [text, setText] = useState('')
  const [query, setQuery] = useState({ q: '', page: 0 })
  const [list, setList] = useState<AccountList>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')

  useEffect(() => {
    adminService
      .search(query.q, query.page, SIZE)
      .then((found) => {
        setList(found)
        setError('')
      })
      .catch((problem) => setError(explain(problem)))
  }, [query])

  const search = (event: FormEvent) => {
    event.preventDefault()
    setQuery({ q: text.trim(), page: 0 })
  }

  const apply = async (userId: string, change: () => Promise<Account>) => {
    setError('')
    setBusy(userId)
    try {
      const changed = await change()
      setList(
        (current) =>
          current && {
            ...current,
            items: current.items.map((it) => (it.userId === userId ? changed : it)),
          },
      )
    } catch (problem) {
      setError(explain(problem))
    } finally {
      setBusy('')
    }
  }

  const actions = (account: Account) => {
    // Không tự thao tác, và chỉ với tài khoản thấp hơn mình.
    if (account.userId === me || rank(account.roleLevel) >= rank(myLevel)) return []
    const roles = ASSIGNABLE.filter((role) => rank(role) < rank(myLevel)).flatMap((role) => {
      const held = account.roleLevel === role
      // Đã ở cấp cao hơn thì role này đã nằm trong đó.
      if (!held && rank(account.roleLevel) > rank(role)) return []
      return {
        label: `${held ? 'Thu hồi' : 'Cấp'} ${NAMES[role]}`,
        run: () => adminService.setRole(account.userId, role, !held),
      }
    })
    const lock = {
      label: account.locked ? 'Mở khoá' : 'Khoá',
      run: () => adminService.setLocked(account.userId, !account.locked),
    }
    return [lock, ...roles]
  }

  const last = list ? Math.max(Math.ceil(list.total / SIZE), 1) - 1 : 0

  return (
    <div className="p-4">
      <section className="mx-auto max-w-256 rounded-3xl bg-white p-6 shadow-card">
        <h1 className="font-display text-2xl font-extrabold tracking-tight">Quản trị tài khoản</h1>
        <form onSubmit={search} className="mt-3 flex gap-2">
          <input
            type="search"
            aria-label="Tìm theo email hoặc tên"
            placeholder="Tìm theo email hoặc tên"
            className={`${inputClass} min-w-0 flex-1`}
            value={text}
            onChange={(event) => setText(event.target.value)}
          />
          <Button type="submit">Tìm</Button>
        </form>
        {error && (
          <p role="alert" className="mt-3 text-sm text-danger">
            {error}
          </p>
        )}
        {list && list.total === 0 && (
          <p className="mt-3 text-sm text-ink-2">Không có tài khoản nào khớp.</p>
        )}
        {list && list.total > 0 && (
          <>
            <ul className="mt-2 divide-y divide-line">
              {list.items.map((account) => (
                <li
                  key={account.userId}
                  aria-label={account.displayName}
                  className="flex flex-wrap items-center justify-between gap-2 py-2"
                >
                  <div className="min-w-0 flex-1 basis-56">
                    <p className="truncate text-sm font-semibold">
                      {account.displayName}
                      <span className="ml-2 rounded-full bg-pc px-2 text-xs text-primary">
                        {NAMES[account.roleLevel]}
                      </span>
                      {account.locked && (
                        <span className="ml-2 rounded-full bg-danger-c px-2 text-xs text-danger">
                          Đã khoá
                        </span>
                      )}
                    </p>
                    <p className="truncate text-xs text-ink-2">{account.email}</p>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {actions(account).map((action) => (
                      <Button
                        key={action.label}
                        variant="outline"
                        disabled={busy === account.userId}
                        onClick={() => void apply(account.userId, action.run)}
                      >
                        {action.label}
                      </Button>
                    ))}
                  </div>
                </li>
              ))}
            </ul>
            <div className="mt-2 flex items-center justify-between gap-3">
              <Button
                variant="outline"
                disabled={query.page === 0}
                onClick={() => setQuery({ ...query, page: query.page - 1 })}
              >
                Trang trước
              </Button>
              <span className="text-sm text-ink-2">
                {query.page + 1}/{last + 1}
              </span>
              <Button
                variant="outline"
                disabled={query.page >= last}
                onClick={() => setQuery({ ...query, page: query.page + 1 })}
              >
                Trang sau
              </Button>
            </div>
          </>
        )}
      </section>
    </div>
  )
}
