import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'

vi.mock('@/services/socialService', () => ({ socialService: { invite: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getByUsername: vi.fn() } }))

const users = vi.mocked(userService)
const summary = {
  userId: '1',
  username: 'binh',
  displayName: 'Bình Trần',
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
  following: false,
}

function open() {
  render(
    <MemoryRouter initialEntries={['/u/binh']}>
      <Routes>
        <Route path="/u/:username" element={<PublicProfilePage />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('PublicProfilePage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('shows the whole profile when the owner allows it', async () => {
    users.getByUsername.mockResolvedValue({
      ...summary,
      avatar: { url512: null, url128: 'http://cdn/128.jpg' },
      bio: 'Thích biển',
      location: 'Huế',
      styles: ['FOOD'],
      interests: ['BEACH'],
    })
    open()

    expect(await screen.findByRole('heading', { name: 'Bình Trần' })).toBeTruthy()
    for (const text of ['@binh', 'Thích biển', 'Huế', 'Ẩm thực', 'Biển']) {
      expect(screen.getByText(text)).toBeTruthy()
    }
    expect(screen.getByRole('img', { name: 'Ảnh của Bình Trần' })).toBeTruthy()
    expect(users.getByUsername).toHaveBeenCalledWith('binh')
  })

  it('says that the rest is limited when only the summary comes back', async () => {
    users.getByUsername.mockResolvedValue(summary)
    open()

    expect(await screen.findByText(/giới hạn ai xem/)).toBeTruthy()
    expect(screen.queryByText('Giới thiệu')).toBeNull()
  })

  it('reloads the profile after the relationship changes', async () => {
    users.getByUsername.mockResolvedValueOnce(summary)
    users.getByUsername.mockResolvedValueOnce({ ...summary, relationship: 'OUTGOING' })
    vi.mocked(socialService.invite).mockResolvedValue('OUTGOING')
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Kết bạn' }))

    expect(await screen.findByRole('button', { name: 'Huỷ lời mời' })).toBeTruthy()
  })

  it.each([
    [404, 'Không tìm thấy người dùng này.'],
    [500, 'Không tải được hồ sơ. Vui lòng thử lại.'],
  ])('explains status %i', async (status, text) => {
    users.getByUsername.mockRejectedValue({ status, message: 'x' })
    open()

    expect((await screen.findByRole('alert')).textContent).toBe(text)
  })
})
