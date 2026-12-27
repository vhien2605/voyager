import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { InviteDialog } from '@/components/trip/InviteDialog'
import { tripService } from '@/services/tripService'

vi.mock('@/services/tripService', () => ({
  tripService: { invitableFriends: vi.fn(), invite: vi.fn() },
}))

const invitableFriends = vi.mocked(tripService.invitableFriends)
const invite = vi.mocked(tripService.invite)

const FRIENDS = [
  { userId: 'a', displayName: 'An', username: 'an', avatarUrl: 'https://cdn/an.jpg' },
  { userId: 'b', displayName: null, username: 'binh', avatarUrl: null },
  { userId: 'c', displayName: null, username: null, avatarUrl: null },
]

function renderDialog() {
  const handlers = { onClose: vi.fn(), onInvited: vi.fn() }
  render(<InviteDialog tripId="t1" {...handlers} />)
  return handlers
}

/** FR-007 phía FE: chọn bạn bè, vai trò, gửi lời mời. */
describe('InviteDialog', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('invites the chosen friends with the chosen role', async () => {
    invitableFriends.mockResolvedValue(FRIENDS)
    invite.mockResolvedValue([])
    const { onInvited } = renderDialog()
    const send = (await screen.findByRole('button', { name: 'Gửi lời mời' })) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    expect(screen.getByText('@binh')).toBeTruthy()
    expect(screen.getByText('Bạn bè Voyager')).toBeTruthy()
    fireEvent.click(screen.getByRole('checkbox', { name: /An/ }))
    fireEvent.click(screen.getByRole('checkbox', { name: /binh/ }))
    fireEvent.click(screen.getByRole('checkbox', { name: /binh/ }))
    fireEvent.click(screen.getByRole('checkbox', { name: /Bạn bè Voyager/ }))
    fireEvent.click(screen.getByRole('radio', { name: 'Chỉ xem' }))
    expect(send.disabled).toBe(false)
    fireEvent.click(send)
    await waitFor(() => expect(onInvited).toHaveBeenCalled())
    expect(invite).toHaveBeenCalledWith('t1', ['a', 'c'], 'VIEWER')
  })

  it('defaults to the editor role', async () => {
    invitableFriends.mockResolvedValue(FRIENDS)
    invite.mockResolvedValue([])
    renderDialog()
    fireEvent.click(await screen.findByRole('checkbox', { name: /An/ }))
    expect(
      (screen.getByRole('radio', { name: 'Cùng lên kế hoạch' }) as HTMLInputElement).checked,
    ).toBe(true)
    fireEvent.click(screen.getByRole('button', { name: 'Gửi lời mời' }))
    await waitFor(() => expect(invite).toHaveBeenCalledWith('t1', ['a'], 'EDITOR'))
  })

  it('says when nobody is left to invite', async () => {
    invitableFriends.mockResolvedValue([])
    renderDialog()
    expect(await screen.findByText('Không còn bạn bè nào để mời.')).toBeTruthy()
  })

  it('reports a failed friend list', async () => {
    invitableFriends.mockRejectedValue({ status: 503, message: 'x' })
    renderDialog()
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Chưa tải được danh sách bạn bè',
    )
  })

  it.each([
    ['LIMIT_EXCEEDED', 422, 'đủ 20 người'],
    ['NOT_INVITABLE', 422, 'không mời được'],
    ['ALREADY_MEMBER', 422, 'đã ở trong chuyến đi'],
    ['TRIP_READ_ONLY', 409, 'đã kết thúc hoặc đã huỷ'],
    [undefined, 503, 'Chưa gửi được lời mời'],
  ])('explains %s', async (code, status, text) => {
    invitableFriends.mockResolvedValue(FRIENDS)
    invite.mockRejectedValue({ status, message: 'x', code })
    const { onInvited } = renderDialog()
    fireEvent.click(await screen.findByRole('checkbox', { name: /An/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Gửi lời mời' }))
    expect((await screen.findByRole('alert')).textContent).toContain(text)
    expect(onInvited).not.toHaveBeenCalled()
  })
})
