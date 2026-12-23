import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ProfilePage } from '@/pages/Profile/ProfilePage'
import { userService } from '@/services/userService'

vi.mock('@/services/authService', () => ({ authService: { changePassword: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn(), updateMe: vi.fn() } }))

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
  preferences: { styles: [], interests: [], budgetMinor: null, budgetCurrency: null },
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
    })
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
})
