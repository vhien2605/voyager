import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TripsPage } from '@/pages/Trips/TripsPage'
import { tripService } from '@/services/tripService'
import type { TripCard, TripDetail } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: {
    listTrips: vi.fn(),
    getRegions: vi.fn(),
    createTrip: vi.fn(),
    myInvitations: vi.fn(),
  },
}))

const listTrips = vi.mocked(tripService.listTrips)
const getRegions = vi.mocked(tripService.getRegions)
const createTrip = vi.mocked(tripService.createTrip)

const card = (over: Partial<TripCard>): TripCard => ({
  id: 't1',
  name: 'Hội An 2 ngày',
  status: 'DRAFT',
  startDate: '2027-01-26',
  endDate: '2027-01-27',
  destinations: [{ kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' }],
  activityCount: 0,
  budgetVnd: null,
  myRole: 'OWNER',
  cover: null,
  updatedAt: '2026-12-27T00:00:00Z',
  ...over,
})

function renderPage() {
  render(
    <MemoryRouter initialEntries={['/trips']}>
      <Routes>
        <Route path="/trips" element={<TripsPage />} />
        <Route path="/trips/:tripId" element={<p>Trang chi tiết</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

/** TC-003 phía FE và TC-019 bước 1–2. */
describe('TripsPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(tripService.myInvitations).mockResolvedValue([])
    getRegions.mockResolvedValue({
      provinces: [{ code: 'DA_NANG', name: 'Đà Nẵng' }],
      destinations: [{ code: 'HOI_AN', name: 'Hội An', provinceCode: 'DA_NANG' }],
    })
  })
  afterEach(cleanup)

  it('shows an empty state with a create button', async () => {
    listTrips.mockResolvedValue({ items: [], page: 0, size: 20, total: 0 })
    renderPage()

    expect(await screen.findByText('Chưa có chuyến đi nào')).toBeTruthy()
    expect(listTrips).toHaveBeenCalledWith('ALL', 0)
    expect(screen.getAllByRole('button', { name: 'Tạo chuyến đi' }).length).toBeGreaterThan(0)
  })

  it('shows each trip with its status, dates, places and role', async () => {
    listTrips.mockResolvedValue({
      items: [
        card({}),
        card({
          id: 't2',
          name: 'Đà Lạt',
          status: 'CONFIRMED',
          startDate: null,
          endDate: null,
          destinations: [],
          activityCount: 5,
          budgetVnd: 3000000,
          myRole: 'VIEWER',
          cover: {
            thumbnailUrl: 'https://cdn/t.jpg',
            displayUrl: 'https://cdn/d.jpg',
            author: 'A',
            license: 'CC BY 4.0',
            licenseUrl: null,
            sourceUrl: 'https://commons/x',
          },
        }),
      ],
      page: 0,
      size: 20,
      total: 2,
    })
    renderPage()

    const first = await screen.findByRole('link', { name: /Hội An 2 ngày/ })
    expect(first.getAttribute('href')).toBe('/trips/t1')
    expect(first.textContent).toContain('Nháp')
    expect(first.textContent).toContain('26/01/2027 – 27/01/2027')
    expect(first.textContent).toContain('Hội An')
    const second = screen.getByRole('link', { name: /Đà Lạt/ })
    expect(second.textContent).toContain('Đã xác nhận')
    expect(second.textContent).toContain('Chưa chọn ngày')
    expect(second.textContent).toContain('5 hoạt động')
    expect(second.textContent).toContain('Chỉ xem')
    expect(second.textContent).toContain('3.000.000 ₫')
    expect(second.querySelector('img')?.getAttribute('src')).toBe('https://cdn/t.jpg')
  })

  it('switches tabs and pages', async () => {
    listTrips.mockResolvedValue({ items: [card({})], page: 0, size: 20, total: 45 })
    renderPage()
    await screen.findByText('Hội An 2 ngày')

    fireEvent.click(screen.getByRole('tab', { name: 'Lịch sử' }))
    await screen.findByText('Hội An 2 ngày')
    expect(listTrips).toHaveBeenLastCalledWith('HISTORY', 0)
    expect(screen.getByRole('tab', { name: 'Lịch sử' }).getAttribute('aria-selected')).toBe('true')

    fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }))
    await vi.waitFor(() => expect(listTrips).toHaveBeenLastCalledWith('HISTORY', 1))
    fireEvent.click(await screen.findByRole('button', { name: 'Trang trước' }))
    await vi.waitFor(() => expect(listTrips).toHaveBeenLastCalledWith('HISTORY', 0))
  })

  it('reports a list that cannot be loaded', async () => {
    listTrips.mockRejectedValue({ status: 503, message: 'x' })
    renderPage()

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Không tải được danh sách chuyến đi',
    )
  })

  it('creates a trip and opens it', async () => {
    listTrips.mockResolvedValue({ items: [], page: 0, size: 20, total: 0 })
    createTrip.mockResolvedValue({ id: 'new-id' } as TripDetail)
    renderPage()
    await screen.findByText('Chưa có chuyến đi nào')

    fireEvent.click(screen.getAllByRole('button', { name: 'Tạo chuyến đi' })[0])
    const dialog = await screen.findByRole('dialog', { name: 'Tạo chuyến đi' })
    fireEvent.change(within(dialog).getByLabelText('Tên chuyến đi'), {
      target: { value: 'Hội An 2 ngày' },
    })
    await within(dialog).findByRole('option', { name: 'Hội An' })
    fireEvent.change(within(dialog).getByLabelText('Thêm điểm đến'), {
      target: { value: 'DESTINATION:HOI_AN' },
    })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }))

    expect(await screen.findByText('Trang chi tiết')).toBeTruthy()
    expect(createTrip).toHaveBeenCalledWith(
      expect.objectContaining({
        name: 'Hội An 2 ngày',
        destinations: [{ kind: 'DESTINATION', code: 'HOI_AN' }],
      }),
    )
  })

  it('closes the create dialog on cancel and still works without the region list', async () => {
    listTrips.mockResolvedValue({ items: [], page: 0, size: 20, total: 0 })
    getRegions.mockRejectedValue({ status: 503, message: 'x' })
    renderPage()
    await screen.findByText('Chưa có chuyến đi nào')

    fireEvent.click(screen.getAllByRole('button', { name: 'Tạo chuyến đi' })[0])
    const dialog = await screen.findByRole('dialog', { name: 'Tạo chuyến đi' })
    expect(
      await within(dialog).findByText(
        'Chưa tải được danh sách điểm đến. Bạn vẫn lưu được chuyến đi.',
      ),
    ).toBeTruthy()

    fireEvent.click(within(dialog).getByRole('button', { name: 'Huỷ' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })
})
