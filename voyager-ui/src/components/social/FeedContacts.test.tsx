import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { Link, MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { FeedContacts } from '@/components/social/FeedContacts'
import { PresenceContext } from '@/contexts/presenceContext'
import { messageService } from '@/services/messageService'
import { socialService } from '@/services/socialService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/services/messageService', () => ({ messageService: { openDirect: vi.fn() } }))

const friend = (userId: string, displayName: string) => ({
  userId,
  username: `u${userId}`,
  displayName,
  avatar: { url512: null, url128: null },
  relationship: 'FRIENDS' as const,
})

function open(online: string[] = []) {
  render(
    <PresenceContext value={new Set(online)}>
      <MemoryRouter>
        <Link to="/other">đi chỗ khác</Link>
        <FeedContacts />
        <Routes>
          <Route path="/messages/:id" element={<p>khung chat</p>} />
        </Routes>
      </MemoryRouter>
    </PresenceContext>,
  )
}
describe('FeedContacts', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('lists friends, the online ones first with their dot, and opens the chat', async () => {
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend('1', 'Chi Lê'), friend('2', 'Bình Trần')],
      total: 2,
    })
    vi.mocked(messageService.openDirect).mockResolvedValue({ id: 'c1' } as never)
    open(['2'])

    const binh = await screen.findByRole('button', { name: /Bình Trần/ })
    const chi = screen.getByRole('button', { name: /Chi Lê/ })
    expect(binh.compareDocumentPosition(chi) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(1)
    expect(socialService.getConnections).toHaveBeenCalledWith('me', 'friends', 0)

    fireEvent.click(binh)

    expect(await screen.findByText('khung chat')).toBeTruthy()
    expect(messageService.openDirect).toHaveBeenCalledWith('2')
  })

  it('says when the chat cannot be opened', async () => {
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend('1', 'Chi Lê')],
      total: 1,
    })
    vi.mocked(messageService.openDirect).mockRejectedValue({ status: 503 })
    open()

    fireEvent.click(await screen.findByRole('button', { name: /Chi Lê/ }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa mở được')
  })

  it('does not pull back someone who went elsewhere while the chat was opening', async () => {
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend('1', 'Chi Lê')],
      total: 1,
    })
    let answer: (value: { id: string }) => void = () => {}
    vi.mocked(messageService.openDirect).mockReturnValue(
      new Promise((done) => (answer = done)) as never,
    )
    open()
    fireEvent.click(await screen.findByRole('button', { name: /Chi Lê/ }))

    fireEvent.click(screen.getByRole('link', { name: 'đi chỗ khác' }))
    await act(async () => answer({ id: 'c1' }))

    expect(screen.queryByText('khung chat')).toBeNull()
  })
})
