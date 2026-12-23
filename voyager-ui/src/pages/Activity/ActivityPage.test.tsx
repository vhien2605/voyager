import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ActivityPage } from '@/pages/Activity/ActivityPage'
import { userService } from '@/services/userService'

vi.mock('@/services/userService', () => ({ userService: { getActivities: vi.fn() } }))

const users = vi.mocked(userService)
const page = (number: number, types: string[], total: number) => ({
  items: types.map((type) => ({ type, occurredAt: '2026-12-23T01:02:03Z' })),
  page: number,
  size: 10,
  total,
})

describe('ActivityPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('names each event and moves between pages', async () => {
    users.getActivities
      .mockResolvedValueOnce(page(0, ['LOGIN', 'AVATAR_CHANGED'], 11))
      .mockResolvedValueOnce(page(1, ['SOMETHING_NEW'], 11))
    render(<ActivityPage />)

    expect(await screen.findByText('Đăng nhập')).toBeTruthy()
    expect(screen.getByText('Đổi ảnh đại diện')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Trang trước' })).toHaveProperty('disabled', true)

    fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }))

    // Loại chưa biết vẫn hiện được.
    expect(await screen.findByText('SOMETHING_NEW')).toBeTruthy()
    expect(users.getActivities).toHaveBeenLastCalledWith(1, 10)
    expect(screen.getByRole('button', { name: 'Trang sau' })).toHaveProperty('disabled', true)
  })

  it('drops the error once a later load succeeds', async () => {
    users.getActivities
      .mockResolvedValueOnce(page(0, ['LOGIN'], 11))
      .mockRejectedValueOnce(new Error('500'))
      .mockResolvedValue(page(0, ['LOGOUT'], 11))
    render(<ActivityPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Trang sau' }))
    await screen.findByRole('alert')

    fireEvent.click(screen.getByRole('button', { name: 'Trang trước' }))

    expect(await screen.findByText('Đăng xuất')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('ignores the late answer of a page already left', async () => {
    let fail: (reason: Error) => void = () => {}
    users.getActivities
      .mockResolvedValueOnce(page(0, ['LOGIN'], 11))
      .mockReturnValueOnce(new Promise((_, reject) => (fail = reject)))
      .mockResolvedValue(page(0, ['LOGOUT'], 11))
    render(<ActivityPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Trang sau' }))
    fireEvent.click(screen.getByRole('button', { name: 'Trang trước' }))
    await screen.findByText('Đăng xuất')

    await act(async () => fail(new Error('500')))

    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('says so when there is nothing yet', async () => {
    users.getActivities.mockResolvedValue(page(0, [], 0))
    render(<ActivityPage />)

    expect(await screen.findByText('Chưa có hoạt động nào.')).toBeTruthy()
  })

  it('says so when the history cannot be loaded', async () => {
    users.getActivities.mockRejectedValue(new Error('500'))
    render(<ActivityPage />)

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được lịch sử')
  })
})
