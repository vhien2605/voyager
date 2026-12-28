import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthContext } from '@/contexts/authContext'
import { PresenceContext } from '@/contexts/presenceContext'
import { PublicProfilePage } from '@/pages/PublicProfile/PublicProfilePage'
import { reviewService } from '@/services/reviewService'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'
import type { Review } from '@/types/review'

vi.mock('@/services/reviewService', () => ({
  reviewService: { listByAuthor: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getByUsername: vi.fn() } }))
const ofAuthor = vi.mocked(reviewService.listByAuthor)
const users = vi.mocked(userService)

const PROFILE = {
  userId: '1',
  username: 'binh',
  displayName: 'Bình Trần',
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
  following: false,
  styles: [],
  interests: [],
}

const review = (id: string, comment: string): Review => ({
  id,
  version: 0,
  author: null,
  scores: [],
  comment,
  tags: [],
  visitedMonth: null,
  photos: [],
  helpfulCount: 0,
  createdAt: '2026-12-01T00:00:00Z',
  editedAt: null,
  place: {
    id: `place-${id}`,
    name: `Địa điểm ${id}`,
    province: { code: 'DA_NANG', label: 'Thành phố Đà Nẵng' },
    destination: null,
    categories: ['BEACH'],
    thumbnailUrl: null,
  },
})

function open() {
  const auth = { user: { profile: { sub: '9' } }, loading: false } as never
  render(
    <AuthContext value={auth}>
      <PresenceContext value={new Set()}>
        <MemoryRouter initialEntries={['/u/binh/reviews']}>
          <Routes>
            <Route path="/u/:username" element={<PublicProfilePage />} />
            <Route path="/u/:username/:tab" element={<PublicProfilePage />} />
          </Routes>
        </MemoryRouter>
      </PresenceContext>
    </AuthContext>,
  )
}

describe('profile reviews tab (place-review TC-020)', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    users.getByUsername.mockResolvedValue(PROFILE)
    vi.mocked(socialService.getConnections).mockResolvedValue({ items: [], total: 0 })
  })
  afterEach(cleanup)

  it('lists the newest first, each with its place', async () => {
    ofAuthor.mockResolvedValue({ items: [review('a', 'rất ổn')], nextCursor: null })
    open()

    expect(await screen.findByText('rất ổn')).toBeTruthy()
    expect(screen.getByRole('link', { name: /Địa điểm a/ }).getAttribute('href')).toBe(
      '/places/place-a',
    )
    expect(screen.getByText('Thành phố Đà Nẵng')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Đánh giá' }).getAttribute('href')).toBe(
      '/u/binh/reviews',
    )
    expect(screen.queryByText('Giới thiệu', { selector: 'h2' })).toBeNull()
    expect(ofAuthor).toHaveBeenCalledWith('1', 'NEWEST', undefined)
  })

  it('switches to the highest and loads more without repeating', async () => {
    ofAuthor
      .mockResolvedValueOnce({ items: [review('a', 'mới nhất')], nextCursor: null })
      .mockResolvedValueOnce({ items: [review('b', 'cao nhất')], nextCursor: 'c1' })
      .mockResolvedValueOnce({
        items: [review('b', 'cao nhất'), review('c', 'tiếp theo')],
        nextCursor: null,
      })
    open()
    await screen.findByText('mới nhất')

    fireEvent.change(screen.getByRole('combobox', { name: 'Sắp xếp' }), {
      target: { value: 'HIGHEST' },
    })
    await screen.findByText('cao nhất')
    expect(screen.queryByText('mới nhất')).toBeNull()
    expect(ofAuthor).toHaveBeenLastCalledWith('1', 'HIGHEST', undefined)

    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))
    await screen.findByText('tiếp theo')
    expect(screen.getAllByText('cao nhất')).toHaveLength(1)
    expect(ofAuthor).toHaveBeenLastCalledWith('1', 'HIGHEST', 'c1')
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('looks like a limited profile when the server refuses', async () => {
    ofAuthor.mockRejectedValue({ status: 404, code: 'PROFILE_UNAVAILABLE' })
    open()

    expect(await screen.findByText(/giới hạn ai xem được hồ sơ/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Thử lại' })).toBeNull()
  })

  it('offers to try again when it cannot be checked', async () => {
    ofAuthor
      .mockRejectedValueOnce({ status: 503, code: 'DEPENDENCY_UNAVAILABLE' })
      .mockResolvedValue({ items: [review('a', 'rất ổn')], nextCursor: null })
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByText('rất ổn')).toBeTruthy()
  })

  it('keeps what is shown when loading more fails', async () => {
    ofAuthor
      .mockResolvedValueOnce({ items: [review('a', 'rất ổn')], nextCursor: 'c1' })
      .mockRejectedValueOnce({ status: 503 })
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))

    expect(await screen.findByRole('alert')).toBeTruthy()
    expect(screen.getByText('rất ổn')).toBeTruthy()
  })

  it('invites the owner to Explore when they have not reviewed anything', async () => {
    users.getByUsername.mockResolvedValue({ ...PROFILE, relationship: 'SELF' })
    ofAuthor.mockResolvedValue({ items: [], nextCursor: null })
    open()

    await waitFor(() =>
      expect(screen.getByRole('link', { name: 'Khám phá địa điểm' }).getAttribute('href')).toBe(
        '/explore',
      ),
    )
  })

  it('lets the owner edit and delete here, and reloads afterwards', async () => {
    users.getByUsername.mockResolvedValue({ ...PROFILE, relationship: 'SELF' })
    ofAuthor
      .mockResolvedValueOnce({ items: [review('a', 'rất ổn')], nextCursor: null })
      .mockResolvedValue({ items: [], nextCursor: null })
    vi.mocked(reviewService.remove).mockResolvedValue()
    open()
    await screen.findByText('rất ổn')
    expect(screen.getByRole('button', { name: 'Sửa' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Có' })).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: 'Xoá' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Xoá' }))

    await screen.findByText('Bạn chưa đánh giá địa điểm nào.')
    expect(reviewService.remove).toHaveBeenCalledWith('a')
  })

  it('only says there is none on somebody else’s profile', async () => {
    ofAuthor.mockResolvedValue({ items: [], nextCursor: null })
    open()

    expect(await screen.findByText('Bình Trần chưa đánh giá địa điểm nào.')).toBeTruthy()
  })
})
