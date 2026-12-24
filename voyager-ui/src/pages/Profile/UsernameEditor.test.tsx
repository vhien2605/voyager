import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { useState } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { UsernameEditor } from '@/pages/Profile/UsernameEditor'
import { userService } from '@/services/userService'
import type { UserProfile } from '@/types/api'

vi.mock('@/services/userService', () => ({ userService: { changeUsername: vi.fn() } }))

const users = vi.mocked(userService)
const profile = { username: 'user_abc123', usernameChangeableAt: null } as UserProfile

function Harness({ initial = profile }: { initial?: UserProfile }) {
  const [value, setValue] = useState(initial)
  return (
    <MemoryRouter>
      <UsernameEditor profile={value} onChange={setValue} />
    </MemoryRouter>
  )
}

function submit(name: string) {
  fireEvent.click(screen.getByRole('button', { name: 'Đổi @username' }))
  fireEvent.change(screen.getByLabelText('@username mới'), { target: { value: name } })
  fireEvent.click(screen.getByRole('button', { name: 'Lưu tên' }))
}

describe('UsernameEditor', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('shows the current name and saves a new one', async () => {
    users.changeUsername.mockResolvedValue({ ...profile, username: 'minhanh' })
    render(<Harness />)
    expect(screen.getByText('@user_abc123')).toBeTruthy()

    submit('minhanh')

    expect(await screen.findByText('@minhanh')).toBeTruthy()
    expect(users.changeUsername).toHaveBeenCalledWith('minhanh')
    expect(screen.queryByLabelText('@username mới')).toBeNull()
  })

  it.each([
    [{ status: 409, code: 'USERNAME_TAKEN' }, 'đã có người dùng'],
    [{ status: 409, code: 'USERNAME_COOLDOWN', availableAt: '2027-01-20T05:00:00Z' }, '20/1/2027'],
    [{ status: 400, field: 'username' }, '3 đến 30 ký tự'],
    [{ status: 0 }, 'Vui lòng thử lại'],
  ])('explains the refusal %o and keeps what was typed', async (error, text) => {
    users.changeUsername.mockRejectedValue({ message: 'x', ...error })
    render(<Harness />)

    submit('minhanh')

    expect((await screen.findByRole('alert')).textContent).toContain(text)
    expect((screen.getByLabelText('@username mới') as HTMLInputElement).value).toBe('minhanh')
  })

  it('says when the next change opens instead of offering it', () => {
    render(<Harness initial={{ ...profile, usernameChangeableAt: '2027-01-20T05:00:00Z' }} />)

    expect(screen.queryByRole('button', { name: 'Đổi @username' })).toBeNull()
    expect(screen.getByText(/20\/1\/2027/)).toBeTruthy()
  })

  it('leaves the name alone when cancelled', () => {
    render(<Harness />)
    fireEvent.click(screen.getByRole('button', { name: 'Đổi @username' }))
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ' }))

    expect(screen.getByText('@user_abc123')).toBeTruthy()
    expect(users.changeUsername).not.toHaveBeenCalled()
  })

  it('returns focus after cancelling, and after saving', async () => {
    users.changeUsername.mockResolvedValue({
      ...profile,
      username: 'minhanh',
      usernameChangeableAt: '2027-01-20T05:00:00Z',
    })
    render(<Harness />)
    fireEvent.click(screen.getByRole('button', { name: 'Đổi @username' }))
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ' }))
    expect(document.activeElement?.textContent).toBe('Đổi @username')

    submit('minhanh')

    const name = await screen.findByRole('link', { name: '@minhanh' })
    expect(document.activeElement).toBe(name)
  })

  it('puts focus back in the box after a refusal', async () => {
    users.changeUsername.mockRejectedValue({ status: 409, code: 'USERNAME_TAKEN', message: 'x' })
    render(<Harness />)

    submit('minhanh')

    await screen.findByRole('alert')
    expect(document.activeElement).toBe(screen.getByLabelText('@username mới'))
  })
})
