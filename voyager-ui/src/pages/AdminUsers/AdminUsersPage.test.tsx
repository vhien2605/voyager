import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminUsersPage } from '@/pages/AdminUsers/AdminUsersPage'
import { adminService } from '@/services/adminService'
import type { Account, RoleLevel } from '@/types/api'

vi.mock('@/services/adminService', () => ({
  adminService: { search: vi.fn(), setLocked: vi.fn(), setRole: vi.fn() },
}))

let level: RoleLevel = 'ADMIN'
vi.mock('@/hooks/useRoleLevel', () => ({ useRoleLevel: () => level }))
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))

const admin = vi.mocked(adminService)

function account(userId: string, roleLevel: RoleLevel, locked = false): Account {
  return { userId, email: `${userId}@x.test`, displayName: userId, roleLevel, locked }
}

function list(items: Account[], total = items.length) {
  return { items, page: 0, size: 5, total }
}

const row = (name: string) => within(screen.getByRole('listitem', { name }))
const buttons = (name: string) =>
  row(name)
    .queryAllByRole('button')
    .map((button) => button.textContent)

describe('AdminUsersPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    level = 'ADMIN'
  })
  afterEach(cleanup)

  it('offers only what the signed-in level may do', async () => {
    admin.search.mockResolvedValue(
      list([account('u', 'USER'), account('m', 'MODERATOR', true), account('me', 'ADMIN')]),
    )
    render(<AdminUsersPage />)
    await screen.findByRole('listitem', { name: 'u' })

    expect(buttons('u')).toEqual(['Khoá', 'Cấp Moderator'])
    expect(buttons('m')).toEqual(['Mở khoá', 'Thu hồi Moderator'])
    expect(buttons('me')).toEqual([])
  })

  it('lets a super admin manage administrators', async () => {
    level = 'SUPER_ADMIN'
    admin.search.mockResolvedValue(list([account('a', 'ADMIN'), account('u', 'USER')]))
    render(<AdminUsersPage />)
    await screen.findByRole('listitem', { name: 'a' })

    expect(buttons('a')).toEqual(['Khoá', 'Thu hồi Admin'])
    expect(buttons('u')).toEqual(['Khoá', 'Cấp Moderator', 'Cấp Admin'])
  })

  it('searches, then applies a change to the row', async () => {
    admin.search.mockResolvedValue(list([account('u', 'USER')], 6))
    admin.setLocked.mockResolvedValue(account('u', 'USER', true))
    admin.setRole.mockResolvedValue(account('u', 'MODERATOR', true))
    render(<AdminUsersPage />)
    await screen.findByRole('listitem', { name: 'u' })

    fireEvent.change(screen.getByLabelText('Tìm theo email hoặc tên'), { target: { value: 'an' } })
    fireEvent.click(screen.getByRole('button', { name: 'Tìm' }))
    await vi.waitFor(() => expect(admin.search).toHaveBeenLastCalledWith('an', 0, 5))
    fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }))
    await vi.waitFor(() => expect(admin.search).toHaveBeenLastCalledWith('an', 1, 5))

    fireEvent.click(row('u').getByRole('button', { name: 'Khoá' }))
    expect(await row('u').findByText('Đã khoá')).toBeTruthy()
    expect(admin.setLocked).toHaveBeenCalledWith('u', true)
    fireEvent.click(row('u').getByRole('button', { name: 'Cấp Moderator' }))
    expect(await row('u').findByText('Moderator')).toBeTruthy()
    expect(admin.setRole).toHaveBeenCalledWith('u', 'MODERATOR', true)
  })

  it.each([
    [403, 'Bạn không đủ quyền cho thao tác này.'],
    [503, 'Chưa thực hiện được. Vui lòng thử lại.'],
  ])('explains a %i answer', async (status, message) => {
    admin.search.mockResolvedValue(list([account('u', 'USER')]))
    admin.setLocked.mockRejectedValue({ status, message: 'x' })
    render(<AdminUsersPage />)
    await screen.findByRole('listitem', { name: 'u' })

    fireEvent.click(row('u').getByRole('button', { name: 'Khoá' }))

    expect((await screen.findByRole('alert')).textContent).toBe(message)
  })

  it('says so when nothing matches or the list cannot be loaded', async () => {
    admin.search.mockResolvedValueOnce(list([])).mockRejectedValue({ status: 403, message: 'x' })
    render(<AdminUsersPage />)
    expect(await screen.findByText('Không có tài khoản nào khớp.')).toBeTruthy()

    fireEvent.change(screen.getByLabelText('Tìm theo email hoặc tên'), { target: { value: 'z' } })
    fireEvent.click(screen.getByRole('button', { name: 'Tìm' }))

    expect((await screen.findByRole('alert')).textContent).toContain('không đủ quyền')
  })
})
