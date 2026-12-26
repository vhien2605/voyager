import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ProfilePage } from '@/pages/Profile/ProfilePage'
import { userService } from '@/services/userService'

vi.mock('@/services/authService', () => ({ authService: { changePassword: vi.fn() } }))
vi.mock('@/services/userService', () => ({
  userService: { getMe: vi.fn(), updateMe: vi.fn(), changeVisibility: vi.fn() },
}))

const users = vi.mocked(userService)
const profile = {
  userId: '1',
  username: 'user_abc123',
  usernameChangeableAt: null,
  visibility: 'MEMBERS' as const,
  version: 0,
  email: 'an@example.test',
  displayName: 'Nguyen An',
  language: 'vi',
  currency: 'VND',
  consents: {},
  bio: null,
  location: null,
  phone: null,
  birthDate: null,
  avatar: { status: 'NONE' as const, url512: null, url128: null, error: null },
  preferences: {
    styles: [],
    interests: [],
    budgetMinor: null,
    budgetCurrency: null,
    personalized: true,
    inviteDismissed: false,
  },
}

async function open() {
  users.getMe.mockResolvedValue(profile)
  render(
    <MemoryRouter>
      <ProfilePage />
    </MemoryRouter>,
  )
  await screen.findByRole('button', { name: 'Lưu hồ sơ' })
}

function type(label: string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

describe('ProfilePage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('saves the edited fields', async () => {
    await open()
    users.updateMe.mockResolvedValue({ ...profile, displayName: 'An Mới', currency: 'USD' })

    type('Tên hiển thị', 'An Mới')
    type('Giới thiệu', 'Thích biển')
    type('Đơn vị tiền tệ', 'USD')
    fireEvent.click(screen.getByRole('button', { name: 'Lưu hồ sơ' }))

    expect(await screen.findByText('Đã lưu hồ sơ.')).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'An Mới' })).toBeTruthy()
    expect(users.updateMe).toHaveBeenCalledWith({
      displayName: 'An Mới',
      bio: 'Thích biển',
      location: '',
      phone: '',
      birthDate: null,
      language: 'vi',
      currency: 'USD',
      version: 0,
    })
  })

  it('does not overwrite a profile that was changed elsewhere', async () => {
    await open()
    users.updateMe.mockRejectedValueOnce({ status: 409, message: 'x', code: 'VERSION_CONFLICT' })
    type('Tên hiển thị', 'Tab cũ')
    fireEvent.click(screen.getByRole('button', { name: 'Lưu hồ sơ' }))
    expect((await screen.findByRole('alert')).textContent).toContain('sửa ở nơi khác')

    users.getMe.mockResolvedValue({ ...profile, displayName: 'Tab mới', version: 4 })
    fireEvent.click(screen.getByRole('button', { name: 'Tải bản mới' }))

    expect(await screen.findByRole('heading', { name: 'Tab mới' })).toBeTruthy()
    expect((screen.getByLabelText('Tên hiển thị') as HTMLInputElement).value).toBe('Tab mới')
    users.updateMe.mockResolvedValue({ ...profile, version: 5 })
    fireEvent.click(screen.getByRole('button', { name: 'Lưu hồ sơ' }))
    await screen.findByText('Đã lưu hồ sơ.')
    expect(users.updateMe).toHaveBeenLastCalledWith(expect.objectContaining({ version: 4 }))
  })

  it('changes who can see the profile at once and keeps what is being typed', async () => {
    await open()
    type('Giới thiệu', 'đang gõ dở')
    users.changeVisibility.mockResolvedValue({ ...profile, visibility: 'FRIENDS' })

    type('Ai xem được hồ sơ', 'FRIENDS')

    expect(await screen.findByText('Đã đổi.')).toBeTruthy()
    expect(users.changeVisibility).toHaveBeenCalledWith('FRIENDS')
    expect((screen.getByLabelText('Ai xem được hồ sơ') as HTMLSelectElement).value).toBe('FRIENDS')
    expect((screen.getByLabelText('Giới thiệu') as HTMLTextAreaElement).value).toBe('đang gõ dở')
  })

  it('goes back to the old level when the change fails', async () => {
    await open()
    users.changeVisibility.mockRejectedValue({ status: 500, message: 'x' })

    type('Ai xem được hồ sơ', 'ONLY_ME')

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa đổi được')
    expect((screen.getByLabelText('Ai xem được hồ sơ') as HTMLSelectElement).value).toBe('MEMBERS')
  })

  it('names the field the server rejected', async () => {
    await open()
    users.updateMe.mockRejectedValue({ status: 400, message: 'x', field: 'phone' })

    fireEvent.click(screen.getByRole('button', { name: 'Lưu hồ sơ' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Số điện thoại')
  })

  it('says so when saving fails for another reason', async () => {
    await open()
    users.updateMe.mockRejectedValue({ status: 500, message: 'x' })

    fireEvent.click(screen.getByRole('button', { name: 'Lưu hồ sơ' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
  })

  it('sends one save for a double submit', async () => {
    await open()
    users.updateMe.mockResolvedValueOnce({ ...profile, version: 1 })
    users.updateMe.mockRejectedValue({ status: 409, message: 'x', code: 'VERSION_CONFLICT' })
    const form = screen.getByRole('button', { name: 'Lưu hồ sơ' }).closest('form')!

    fireEvent.submit(form)
    fireEvent.submit(form)

    expect(await screen.findByText('Đã lưu hồ sơ.')).toBeTruthy()
    expect(users.updateMe).toHaveBeenCalledTimes(1)
    expect(screen.queryByText(/sửa ở nơi khác/)).toBeNull()
  })
})
