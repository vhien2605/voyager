import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PresenceContext } from '@/contexts/presenceContext'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { feedService } from '@/services/feedService'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'

vi.mock('@/services/socialService', () => ({
  socialService: { invite: vi.fn(), getConnections: vi.fn(), follow: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getByUsername: vi.fn() } }))
vi.mock('@/services/feedService', () => ({ feedService: { ofAuthor: vi.fn() } }))
vi.mock('@/components/post/PostCard', () => ({
  PostCard: ({ post }: { post: { text: string } }) => <article>{post.text}</article>,
}))
vi.mock('@/components/post/ComposerBox', () => ({ ComposerBox: () => <p>ô đăng</p> }))

const users = vi.mocked(userService)
const summary = {
  userId: '1',
  username: 'binh',
  displayName: 'Bình Trần',
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
  following: false,
}

let run = 0

function open(path = '/u/binh', online: string[] = []) {
  render(
    <PresenceContext value={new Set(online)}>
      <MemoryRouter initialEntries={[{ pathname: path, key: `ho-so${++run}` }]}>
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
    vi.mocked(feedService.ofAuthor).mockResolvedValue({ items: [], nextCursor: null })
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

  const about = () => screen.getByRole('heading', { name: 'Giới thiệu' })
  const onePost = { items: [{ id: 'p1', text: 'bài của Bình' } as never], nextCursor: null }
  const before = (first: Element, second: Element) =>
    !!(first.compareDocumentPosition(second) & Node.DOCUMENT_POSITION_FOLLOWING)

  it('puts the posts before the introduction', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    vi.mocked(feedService.ofAuthor).mockResolvedValue(onePost)
    open()

    await screen.findByText('bài của Bình')
    expect(
      before(
        screen.getByRole('heading', { name: 'Bài viết' }),
        screen.getByRole('heading', { name: 'Giới thiệu' }),
      ),
    ).toBe(true)
    expect(screen.getByRole('link', { name: 'Bài viết' }).getAttribute('href')).toBe('/u/binh')
    const tabs = [...screen.getByRole('navigation', { name: 'Mục hồ sơ' }).children]
    expect(tabs.map((it) => it.textContent).slice(0, 2)).toEqual(['Bài viết', 'Giới thiệu'])
    expect(tabs[1].getAttribute('href')).toBe('/u/binh/about')
    // Màn hẹp: phần giới thiệu không nằm dưới danh sách bài cuộn mãi.
    const about = screen.getByRole('heading', { name: 'Giới thiệu' })
    expect(about.closest('.max-md\\:hidden')).toBeTruthy()
    expect(screen.queryByText('ô đăng')).toBeNull()
    expect(feedService.ofAuthor).toHaveBeenCalledWith('1', undefined)
  })

  it('has the introduction on its own tab, at every width', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    open('/u/binh/about')

    const about = await screen.findByRole('heading', { name: 'Giới thiệu' })
    expect(about.closest('.max-md\\:hidden')).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Bài viết' })).toBeNull()
    expect(feedService.ofAuthor).not.toHaveBeenCalled()
  })

  it('shows the posts of a closed profile while the rest stays closed', async () => {
    users.getByUsername.mockResolvedValue(summary)
    vi.mocked(feedService.ofAuthor).mockResolvedValue(onePost)
    open()

    expect(await screen.findByText('bài của Bình')).toBeTruthy()
    expect(screen.getByText(/giới hạn ai xem/)).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Giới thiệu' })).toBeNull()
    expect(socialService.getConnections).not.toHaveBeenCalled()
  })

  it('offers the composer on my own page only', async () => {
    users.getByUsername.mockResolvedValue({
      ...summary,
      relationship: 'SELF',
      styles: [],
      interests: [],
    })
    open()

    expect(await screen.findByText('ô đăng')).toBeTruthy()
  })

  it('says the same friendly line whenever there is nothing to show', async () => {
    users.getByUsername.mockResolvedValue(summary)
    open()

    expect(await screen.findByText('Chưa có bài viết nào để hiện.')).toBeTruthy()
  })

  it('leaves the page as before when the posts answer 404', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    vi.mocked(feedService.ofAuthor).mockRejectedValue({ status: 404 })
    open()

    await screen.findByRole('heading', { name: 'Giới thiệu' })
    await vi.waitFor(() => expect(screen.queryByRole('heading', { name: 'Bài viết' })).toBeNull())
    expect(screen.getAllByRole('link', { name: 'Giới thiệu' })).toHaveLength(1)
    expect(about().closest('.max-md\\:hidden')).toBeNull()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('keeps the posts off the list tabs', async () => {
    users.getByUsername.mockResolvedValue({ ...summary, styles: [], interests: [] })
    open('/u/binh/followers')

    await screen.findByRole('heading', { name: 'Người theo dõi' })
    expect(feedService.ofAuthor).not.toHaveBeenCalled()
  })

  it('reads the posts again once the relationship changed', async () => {
    users.getByUsername.mockResolvedValueOnce(summary)
    users.getByUsername.mockResolvedValue({ ...summary, relationship: 'OUTGOING' })
    vi.mocked(socialService.invite).mockResolvedValue('OUTGOING')
    open()
    await screen.findByText('Chưa có bài viết nào để hiện.')

    fireEvent.click(screen.getByRole('button', { name: 'Kết bạn' }))

    await vi.waitFor(() => expect(feedService.ofAuthor).toHaveBeenCalledTimes(2))
  })
})
