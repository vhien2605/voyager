import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MemberPanel } from '@/components/trip/MemberPanel'
import { tripService } from '@/services/tripService'
import type { TripDetail, TripMember } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: {
    changeMemberRole: vi.fn(),
    removeMember: vi.fn(),
    cancelInvitation: vi.fn(),
    invitableFriends: vi.fn(),
    invite: vi.fn(),
  },
}))

const changeMemberRole = vi.mocked(tripService.changeMemberRole)
const removeMember = vi.mocked(tripService.removeMember)
const cancelInvitation = vi.mocked(tripService.cancelInvitation)
const invitableFriends = vi.mocked(tripService.invitableFriends)

const OWNER: TripMember = {
  userId: 'o',
  role: 'OWNER',
  displayName: 'Lan',
  username: 'lan',
  avatarUrl: 'https://cdn/lan.jpg',
}
const MINH: TripMember = {
  userId: 'm',
  role: 'EDITOR',
  displayName: 'Minh',
  username: null,
  avatarUrl: null,
}
const NAMELESS: TripMember = {
  userId: 'x',
  role: 'VIEWER',
  displayName: null,
  username: null,
  avatarUrl: null,
}
const TRIP = {
  id: 't1',
  status: 'PLANNING',
  myRole: 'OWNER',
  members: [OWNER, MINH, NAMELESS],
  pendingInvitations: [
    {
      id: 'i1',
      userId: 'h',
      role: 'VIEWER',
      status: 'PENDING',
      createdAt: '2027-01-01T00:00:00Z',
      invitee: { userId: 'h', role: 'VIEWER', displayName: 'Hà', username: null, avatarUrl: null },
    },
  ],
} as unknown as TripDetail

function renderPanel(trip: TripDetail = TRIP, me = 'o') {
  const handlers = { onMembers: vi.fn(), onReload: vi.fn(), onLeft: vi.fn() }
  render(<MemberPanel trip={trip} me={me} {...handlers} />)
  return handlers
}

/** FR-007 phía FE: danh sách thành viên, đổi vai trò, bỏ, rời, lời mời chờ. */
describe('MemberPanel', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('lists members with names, avatars and roles', () => {
    renderPanel()
    const list = screen.getByRole('list', { name: 'Thành viên' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(3)
    expect(items[0].textContent).toContain('Lan')
    expect(items[0].textContent).toContain('@lan')
    expect(items[0].textContent).toContain('Chủ chuyến đi')
    expect(items[0].querySelector('img')?.getAttribute('src')).toBe('https://cdn/lan.jpg')
    expect(items[2].textContent).toContain('Thành viên Voyager')
    expect(screen.getByText('3 thành viên · 1 lời mời đang chờ')).toBeTruthy()
  })

  it('lets the owner change a role', async () => {
    changeMemberRole.mockResolvedValue([OWNER, { ...MINH, role: 'VIEWER' }, NAMELESS])
    const { onMembers } = renderPanel()
    expect(screen.queryByRole('combobox', { name: 'Vai trò của Lan' })).toBeNull()
    fireEvent.change(screen.getByRole('combobox', { name: 'Vai trò của Minh' }), {
      target: { value: 'VIEWER' },
    })
    await waitFor(() => expect(onMembers).toHaveBeenCalled())
    expect(changeMemberRole).toHaveBeenCalledWith('t1', 'm', 'VIEWER')
    expect(onMembers.mock.calls[0][0][1].role).toBe('VIEWER')
  })

  it('reports a failed role change', async () => {
    changeMemberRole.mockRejectedValue({ status: 503, message: 'x' })
    renderPanel()
    fireEvent.change(screen.getByRole('combobox', { name: 'Vai trò của Minh' }), {
      target: { value: 'VIEWER' },
    })
    expect((await screen.findByRole('alert')).textContent).toContain('Chưa đổi được vai trò')
  })

  it('removes a member after confirmation', async () => {
    removeMember.mockResolvedValue()
    const { onReload } = renderPanel()
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ Minh khỏi chuyến đi' }))
    const dialog = screen.getByRole('dialog', { name: 'Bỏ thành viên?' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Bỏ khỏi chuyến đi' }))
    await waitFor(() => expect(onReload).toHaveBeenCalled())
    expect(removeMember).toHaveBeenCalledWith('t1', 'm')
  })

  it('cancels a pending invitation', async () => {
    cancelInvitation.mockResolvedValue()
    const { onReload } = renderPanel()
    const pending = screen.getByRole('list', { name: 'Lời mời đang chờ' })
    expect(pending.textContent).toContain('Hà')
    expect(pending.textContent).toContain('Chỉ xem')
    fireEvent.click(within(pending).getByRole('button', { name: 'Huỷ lời mời gửi Hà' }))
    await waitFor(() => expect(onReload).toHaveBeenCalled())
    expect(cancelInvitation).toHaveBeenCalledWith('t1', 'i1')
  })

  it('reloads when the invitation was already answered', async () => {
    cancelInvitation.mockRejectedValue({
      status: 409,
      message: 'x',
      code: 'INVITATION_NOT_PENDING',
    })
    const { onReload } = renderPanel()
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ lời mời gửi Hà' }))
    expect((await screen.findByRole('alert')).textContent).toContain('đã được trả lời')
    expect(onReload).toHaveBeenCalled()
  })

  it('opens the invite dialog for the owner of an editable trip', async () => {
    invitableFriends.mockResolvedValue([])
    renderPanel()
    fireEvent.click(screen.getByRole('button', { name: 'Mời bạn bè' }))
    expect(await screen.findByRole('dialog', { name: 'Mời bạn bè' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Đóng' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('hides owner tools on a finished trip', () => {
    renderPanel({ ...TRIP, status: 'COMPLETED' })
    expect(screen.queryByRole('button', { name: 'Mời bạn bè' })).toBeNull()
  })

  it('lets a member leave but not manage others', async () => {
    removeMember.mockResolvedValue()
    const { onLeft } = renderPanel(
      { ...TRIP, myRole: 'EDITOR', pendingInvitations: undefined },
      'm',
    )
    expect(screen.queryByRole('combobox')).toBeNull()
    expect(screen.queryByRole('button', { name: /^Bỏ / })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Mời bạn bè' })).toBeNull()
    expect(screen.getByText('3 thành viên')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Rời chuyến đi' }))
    fireEvent.click(
      within(screen.getByRole('dialog', { name: 'Rời chuyến đi?' })).getByRole('button', {
        name: 'Rời chuyến đi',
      }),
    )
    await waitFor(() => expect(onLeft).toHaveBeenCalled())
    expect(removeMember).toHaveBeenCalledWith('t1', 'm')
  })

  it('does not offer leaving to the owner or an unknown user', () => {
    renderPanel()
    expect(screen.queryByRole('button', { name: 'Rời chuyến đi' })).toBeNull()
    cleanup()
    renderPanel({ ...TRIP, myRole: 'VIEWER' }, '')
    expect(screen.queryByRole('button', { name: 'Rời chuyến đi' })).toBeNull()
  })

  it('reloads after sending invitations', async () => {
    invitableFriends.mockResolvedValue([
      { userId: 'a', displayName: 'An', username: null, avatarUrl: null },
    ])
    vi.mocked(tripService.invite).mockResolvedValue([])
    const { onReload } = renderPanel()
    fireEvent.click(screen.getByRole('button', { name: 'Mời bạn bè' }))
    fireEvent.click(await screen.findByRole('checkbox', { name: /An/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Gửi lời mời' }))
    await waitFor(() => expect(onReload).toHaveBeenCalled())
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('keeps everyone when a confirmation is dismissed', () => {
    renderPanel()
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ Minh khỏi chuyến đi' }))
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ' }))
    expect(screen.queryByRole('dialog')).toBeNull()
    cleanup()
    renderPanel({ ...TRIP, myRole: 'VIEWER' }, 'x')
    fireEvent.click(screen.getByRole('button', { name: 'Rời chuyến đi' }))
    fireEvent.click(screen.getByRole('button', { name: 'Huỷ' }))
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(removeMember).not.toHaveBeenCalled()
  })
})
