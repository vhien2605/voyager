import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TripInvitations } from '@/components/trip/TripInvitations'
import { tripService } from '@/services/tripService'
import type { InvitationForMe, TripDetail } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: { myInvitations: vi.fn(), acceptInvitation: vi.fn(), declineInvitation: vi.fn() },
}))

const myInvitations = vi.mocked(tripService.myInvitations)
const acceptInvitation = vi.mocked(tripService.acceptInvitation)
const declineInvitation = vi.mocked(tripService.declineInvitation)

const invitation = (id: string, name: string): InvitationForMe => ({
  id,
  role: 'EDITOR',
  createdAt: '2027-01-01T00:00:00Z',
  trip: { id: `trip-${id}`, name },
  owner: { userId: 'o', role: 'OWNER', displayName: 'Lan', username: 'lan', avatarUrl: null },
})

function renderList() {
  render(
    <MemoryRouter initialEntries={['/trips']}>
      <Routes>
        <Route path="/trips" element={<TripInvitations />} />
        <Route path="/trips/:tripId" element={<p>Trang chi tiết</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

/** FR-007 phía FE: lời mời gửi tới mình ở trang Chuyến đi. */
describe('TripInvitations', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('shows nothing without invitations or when loading fails', async () => {
    myInvitations.mockResolvedValue([])
    renderList()
    await waitFor(() => expect(myInvitations).toHaveBeenCalled())
    expect(screen.queryByRole('region')).toBeNull()
    cleanup()
    myInvitations.mockRejectedValue({ status: 503 })
    renderList()
    await waitFor(() => expect(myInvitations).toHaveBeenCalledTimes(2))
    expect(screen.queryByRole('region')).toBeNull()
  })

  it('accepts an invitation and opens the trip', async () => {
    myInvitations.mockResolvedValue([invitation('i1', 'Hội An')])
    acceptInvitation.mockResolvedValue({ id: 'trip-i1' } as TripDetail)
    renderList()
    const region = await screen.findByRole('region', { name: 'Lời mời tham gia chuyến đi' })
    expect(region.textContent).toContain('Lan mời bạn tham gia')
    expect(region.textContent).toContain('Hội An')
    expect(region.textContent).toContain('Cùng lên kế hoạch')
    fireEvent.click(screen.getByRole('button', { name: 'Chấp nhận lời mời vào Hội An' }))
    expect(await screen.findByText('Trang chi tiết')).toBeTruthy()
    expect(acceptInvitation).toHaveBeenCalledWith('i1')
  })

  it('declines an invitation', async () => {
    myInvitations.mockResolvedValue([invitation('i1', 'Hội An'), invitation('i2', 'Huế')])
    declineInvitation.mockResolvedValue()
    renderList()
    fireEvent.click(await screen.findByRole('button', { name: 'Từ chối lời mời vào Hội An' }))
    await waitFor(() => expect(screen.queryByText('Hội An')).toBeNull())
    expect(declineInvitation).toHaveBeenCalledWith('i1')
    expect(screen.getByText('Huế')).toBeTruthy()
  })

  it('drops an invitation that is no longer valid', async () => {
    myInvitations.mockResolvedValue([invitation('i1', 'Hội An'), invitation('i2', 'Huế')])
    acceptInvitation.mockRejectedValue({
      status: 409,
      message: 'x',
      code: 'INVITATION_NOT_PENDING',
    })
    renderList()
    fireEvent.click(await screen.findByRole('button', { name: 'Chấp nhận lời mời vào Hội An' }))
    expect((await screen.findByRole('alert')).textContent).toContain('không còn hiệu lực')
    expect(screen.queryByText('Hội An')).toBeNull()
  })

  it('explains a full trip and other failures', async () => {
    myInvitations.mockResolvedValue([invitation('i1', 'Hội An')])
    acceptInvitation.mockRejectedValueOnce({ status: 422, message: 'x', code: 'LIMIT_EXCEEDED' })
    renderList()
    fireEvent.click(await screen.findByRole('button', { name: 'Chấp nhận lời mời vào Hội An' }))
    expect((await screen.findByRole('alert')).textContent).toContain('đã đủ 20 người')
    declineInvitation.mockRejectedValueOnce({ status: 503, message: 'x' })
    fireEvent.click(screen.getByRole('button', { name: 'Từ chối lời mời vào Hội An' }))
    await waitFor(() =>
      expect(screen.getByRole('alert').textContent).toContain('Chưa trả lời được lời mời'),
    )
    expect(screen.getByText('Hội An')).toBeTruthy()
  })
})
