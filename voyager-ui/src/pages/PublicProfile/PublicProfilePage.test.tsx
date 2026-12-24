import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PresenceContext } from '@/contexts/presenceContext'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'

vi.mock('@/services/socialService', () => ({
  socialService: { invite: vi.fn(), getConnections: vi.fn(), follow: vi.fn() },
}))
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

function open(path = '/u/binh', online: string[] = []) {
  render(
    <PresenceContext value={new Set(online)}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/u/:username" element={<PublicProfilePage />} />
          <Route path="/u/:username/:tab" element={<PublicProfilePage />} />
        </Routes>
      </MemoryRouter>
    </PresenceContext>,
  )
}

describe('PublicProfilePage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(socialService.getConnections).mockResolvedValue({ items: [], total: 0 })
  })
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

  it('shows friends on the profile and in their own tab', async () => {
    const chi = { ...summary, userId: '2', username: 'chi', displayName: 'Chi Lê' }
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    vi.mocked(socialService.getConnections).mockResolvedValue({ items: [chi], total: 1 })
    open()

    expect((await screen.findByRole('link', { name: 'Chi Lê' })).getAttribute('href')).toBe(
      '/u/chi',
    )
    fireEvent.click(screen.getByRole('link', { name: 'Người theo dõi' }))

    expect(await screen.findByRole('heading', { name: 'Người theo dõi (1)' })).toBeTruthy()
    expect(socialService.getConnections).toHaveBeenLastCalledWith('1', 'followers', 0)
  })

  it('follows, and explains when that is no longer allowed', async () => {
    users.getByUsername.mockResolvedValueOnce({ ...summary, styles: [], interests: [] })
    users.getByUsername.mockResolvedValue({
      ...summary,
      styles: [],
      interests: [],
      following: true,
    })
    vi.mocked(socialService.follow).mockRejectedValueOnce({ status: 403, code: 'NOT_FOLLOWABLE' })
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Theo dõi' }))
    expect((await screen.findByRole('alert')).textContent).toContain('không cho theo dõi')
    fireEvent.click(screen.getByRole('button', { name: 'Theo dõi' }))

    expect(await screen.findByRole('button', { name: 'Đang theo dõi' })).toBeTruthy()
  })

  it('offers no lists and no follow button on a limited profile', async () => {
    users.getByUsername.mockResolvedValue(summary)
    open('/u/binh/friends')

    expect(await screen.findByText(/giới hạn ai xem/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Theo dõi' })).toBeNull()
    expect(socialService.getConnections).not.toHaveBeenCalled()
  })

  it('marks an online friend on their profile, in the preview and in the list', async () => {
    const chi = { ...summary, userId: '2', username: 'chi', displayName: 'Chi Lê' }
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    vi.mocked(socialService.getConnections).mockResolvedValue({ items: [chi], total: 1 })
    open('/u/binh', ['1', '2'])

    await screen.findByRole('link', { name: /Chi Lê/ })
    // Ảnh đại diện của hồ sơ và ô trong thẻ Bạn bè.
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(2)
    fireEvent.click(screen.getByRole('link', { name: 'Người theo dõi' }))
    await screen.findByText('@chi')
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(2)
  })

  it('shows no dot for someone the server did not name', async () => {
    users.getByUsername.mockResolvedValue(summary)
    open('/u/binh', ['2'])

    await screen.findByRole('heading', { name: 'Bình Trần' })
    expect(screen.queryByRole('img', { name: 'Đang online' })).toBeNull()
  })

  it.each([
    [404, 'Không tìm thấy người dùng này.'],
    [500, 'Không tải được hồ sơ. Vui lòng thử lại.'],
  ])('explains status %i', async (status, text) => {
    users.getByUsername.mockRejectedValue({ status, message: 'x' })
    open()

    expect((await screen.findByRole('alert')).textContent).toBe(text)
  })

  it('keeps the follow button focusable while it is sending', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    vi.mocked(socialService.follow).mockImplementation(() => new Promise(() => {}))
    open()
    const button = await screen.findByRole<HTMLButtonElement>('button', { name: 'Theo dõi' })

    fireEvent.click(button)
    fireEvent.click(button)

    expect(button.disabled).toBe(false)
    expect(button.getAttribute('aria-disabled')).toBe('true')
    expect(socialService.follow).toHaveBeenCalledTimes(1)
  })

  it('offers to write to friends only', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, relationship: 'FRIENDS' })
    open()
    expect(await screen.findByRole('button', { name: 'Nhắn tin' })).toBeTruthy()
    cleanup()

    users.getByUsername.mockResolvedValue(summary)
    open()
    await screen.findByRole('button', { name: 'Kết bạn' })
    expect(screen.queryByRole('button', { name: 'Nhắn tin' })).toBeNull()
  })
})
