import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TripDetailPage } from '@/pages/TripDetail/TripDetailPage'
import { tripService } from '@/services/tripService'
import type { TripDetail } from '@/types/trip'

vi.mock('@/services/tripService', () => ({ tripService: { getTrip: vi.fn() } }))

const getTrip = vi.mocked(tripService.getTrip)

const TRIP: TripDetail = {
  id: 't1',
  name: 'Hội An 2 ngày',
  status: 'DRAFT',
  startDate: '2027-01-26',
  endDate: '2027-01-27',
  destinations: [
    { kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' },
    { kind: 'PROVINCE', code: 'DA_NANG', name: 'Đà Nẵng' },
  ],
  activityCount: 0,
  budgetVnd: 20000000,
  myRole: 'OWNER',
  cover: null,
  updatedAt: '2026-12-27T00:00:00Z',
  description: 'Đi cùng gia đình',
  travelers: 4,
  goals: ['CULTURE', 'NATURE'],
  goalNote: 'săn mây',
  revision: 1,
  members: [
    {
      userId: 'u1',
      role: 'OWNER',
      displayName: 'Lan',
      username: 'lan',
      avatarUrl: null,
    },
    { userId: 'u2', role: 'EDITOR', displayName: null, username: null, avatarUrl: null },
  ],
  dayCount: 2,
}

function renderPage(id = 't1') {
  render(
    <MemoryRouter initialEntries={[`/trips/${id}`]}>
      <Routes>
        <Route path="/trips/:tripId" element={<TripDetailPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

/** TC-001 (đọc lại) và TC-003 (người ngoài nhận 404) phía FE. */
describe('TripDetailPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('shows the trip details and its status', async () => {
    getTrip.mockResolvedValue(TRIP)
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Hội An 2 ngày' })).toBeTruthy()
    expect(getTrip).toHaveBeenCalledWith('t1')
    expect(screen.getByRole('status', { name: 'Trạng thái' }).textContent).toContain('Nháp')
    expect(screen.getByText('26/01/2027 – 27/01/2027 · 2 ngày')).toBeTruthy()
    expect(screen.getByText('4 người')).toBeTruthy()
    expect(screen.getByText('20.000.000 ₫')).toBeTruthy()
    expect(screen.getByText('Hội An, Đà Nẵng')).toBeTruthy()
    expect(screen.getByText('Văn hoá, Thiên nhiên · săn mây')).toBeTruthy()
    expect(screen.getByText('Đi cùng gia đình')).toBeTruthy()
    expect(document.title).toBe('Hội An 2 ngày · Voyager')
    // Lịch trình là tab mặc định; chưa có hoạt động.
    expect(screen.getByRole('tab', { name: 'Lịch trình' }).getAttribute('aria-selected')).toBe(
      'true',
    )
    expect(screen.getByText('Chưa có hoạt động nào')).toBeTruthy()
  })

  it('lists members with their roles', async () => {
    getTrip.mockResolvedValue(TRIP)
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    fireEvent.click(screen.getByRole('tab', { name: 'Thành viên' }))

    const list = screen.getByRole('list', { name: 'Thành viên' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows[0].textContent).toContain('Lan')
    expect(rows[0].textContent).toContain('Chủ chuyến đi')
    // Tên chưa đọc được từ user-service thì vẫn hiện vai trò.
    expect(rows[1].textContent).toContain('Thành viên Voyager')
    expect(rows[1].textContent).toContain('Cùng lên kế hoạch')
  })

  it('fills in what is missing on a bare trip', async () => {
    getTrip.mockResolvedValue({
      ...TRIP,
      startDate: null,
      endDate: null,
      destinations: [],
      budgetVnd: null,
      goals: [],
      goalNote: null,
      description: null,
      travelers: 1,
      dayCount: 0,
    })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    expect(screen.getByText('Chưa chọn ngày')).toBeTruthy()
    expect(screen.getByText('Chưa chọn điểm đến')).toBeTruthy()
    expect(screen.getByText('Chưa đặt ngân sách')).toBeTruthy()
    expect(screen.getByText('Chưa chọn mục tiêu')).toBeTruthy()
    expect(screen.getByText('1 người')).toBeTruthy()
  })

  it('says the trip does not exist to someone outside it', async () => {
    getTrip.mockRejectedValue({ status: 404, message: 'x', code: 'TRIP_NOT_FOUND' })
    renderPage('other')

    expect(await screen.findByRole('heading', { name: 'Không tìm thấy chuyến đi' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Về danh sách chuyến đi' }).getAttribute('href')).toBe(
      '/trips',
    )
  })

  it('reports other failures', async () => {
    getTrip.mockRejectedValue({ status: 503, message: 'x' })
    renderPage()

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được chuyến đi')
  })
})
