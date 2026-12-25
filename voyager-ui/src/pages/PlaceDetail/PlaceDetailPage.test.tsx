import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PlaceDetailPage } from '@/pages/PlaceDetail/PlaceDetailPage'
import { placeService } from '@/services/placeService'
import type { PlaceDetail } from '@/types/place'

vi.mock('@/services/placeService', () => ({ placeService: { getPlace: vi.fn() } }))

const getPlace = vi.mocked(placeService.getPlace)
const closedWeek = [2, 3, 4, 5, 6, 7].map((dayOfWeek) => ({ dayOfWeek, periods: [] }))

/** Fixture A, B, C của TC-011, ở dạng JSON của API. */
const A: PlaceDetail = {
  id: '7e570000-0000-4000-8000-0000000000a1',
  name: 'Bảo tàng thử nghiệm',
  description: 'Mô tả thử nghiệm',
  area: 'HOI_AN',
  address: '1 Đường Thử',
  categories: ['CULTURE'],
  latitude: null,
  longitude: null,
  openingHours: {
    known: true,
    days: [
      {
        dayOfWeek: 1,
        periods: [
          { opens: '07:00', closes: '11:00', allDay: false },
          { opens: '13:00', closes: '17:00', allDay: false },
        ],
      },
      ...closedWeek,
    ],
  },
  ticketPrice: { minVnd: 0, maxVnd: 120000, note: null },
  suggestedDurationMinutes: 120,
  photos: [],
  dataUpdatedOn: '2026-12-25',
  providerPhotosAvailable: false,
}
const B: PlaceDetail = {
  ...A,
  id: '7e570000-0000-4000-8000-0000000000b1',
  name: 'Khách sạn thử nghiệm',
  area: 'DA_NANG',
  categories: ['HOTEL'],
  ticketPrice: null,
  suggestedDurationMinutes: null,
}
const C: PlaceDetail = {
  ...B,
  id: '7e570000-0000-4000-8000-0000000000c1',
  name: 'Quán chưa có giờ',
  categories: ['CAFE'],
  openingHours: { known: false, days: [] },
}

function open(id: string) {
  render(
    <MemoryRouter initialEntries={[`/places/${id}`]}>
      <Routes>
        <Route path="/places/:placeId" element={<PlaceDetailPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('PlaceDetailPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('TC-035 shows every field, the week and the reference-data notice', async () => {
    getPlace.mockResolvedValue(A)
    open(A.id)

    expect(await screen.findByRole('heading', { name: 'Bảo tàng thử nghiệm' })).toBeTruthy()
    for (const text of ['Mô tả thử nghiệm', 'Văn hoá', 'Hội An', '1 Đường Thử']) {
      expect(screen.getByText(text)).toBeTruthy()
    }
    expect(screen.getByText('0 – 120.000 ₫')).toBeTruthy()
    expect(screen.getByText('Khoảng 2 giờ')).toBeTruthy()
    expect(
      screen.getByText('Cập nhật 2026-12-25. Giờ mở cửa và giá vé có thể thay đổi.'),
    ).toBeTruthy()
    expect(getPlace).toHaveBeenCalledWith(A.id)

    const rows = within(screen.getByRole('table', { name: 'Giờ mở cửa' })).getAllByRole('row')
    expect(rows.map((row) => row.textContent)).toEqual([
      'Thứ 207:00–11:00, 13:00–17:00',
      'Thứ 3Đóng cửa',
      'Thứ 4Đóng cửa',
      'Thứ 5Đóng cửa',
      'Thứ 6Đóng cửa',
      'Thứ 7Đóng cửa',
      'Chủ nhậtĐóng cửa',
    ])
  })

  it('TC-035 a hotel offers no booking and no room price', async () => {
    getPlace.mockResolvedValue(B)
    open(B.id)

    expect(await screen.findByRole('heading', { name: 'Khách sạn thử nghiệm' })).toBeTruthy()
    expect(screen.getByText('Khách sạn')).toBeTruthy()
    expect(screen.queryByText(/Đặt phòng/i)).toBeNull()
    expect(screen.queryByText(/giá phòng/i)).toBeNull()
    expect(screen.queryByText(/₫/)).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('TC-035 unknown hours are said to be unknown, not closed', async () => {
    getPlace.mockResolvedValue(C)
    open(C.id)

    expect(await screen.findByText('Chưa có thông tin giờ mở cửa')).toBeTruthy()
    expect(screen.queryByText('Đóng cửa')).toBeNull()
    expect(screen.queryByRole('table')).toBeNull()
  })

  it('names all-day periods and other durations', async () => {
    getPlace.mockResolvedValue({
      ...A,
      suggestedDurationMinutes: 90,
      ticketPrice: { minVnd: 50000, maxVnd: 50000, note: 'Trẻ em miễn phí' },
      openingHours: {
        known: true,
        days: [
          { dayOfWeek: 1, periods: [{ opens: null, closes: null, allDay: true }] },
          ...closedWeek,
        ],
      },
    })
    open(A.id)

    expect(await screen.findByText('Mở cả ngày')).toBeTruthy()
    expect(screen.getByText('Khoảng 1 giờ 30 phút')).toBeTruthy()
    expect(screen.getByText('50.000 ₫')).toBeTruthy()
    expect(screen.getByText('Trẻ em miễn phí')).toBeTruthy()
  })

  it('says minutes when the visit is short', async () => {
    getPlace.mockResolvedValue({ ...A, suggestedDurationMinutes: 45 })
    open(A.id)

    expect(await screen.findByText('Khoảng 45 phút')).toBeTruthy()
  })

  it.each([404, 400])('TC-038 a %i shows the place-not-found page', async (status) => {
    getPlace.mockRejectedValue({ status, message: 'x' })
    open('x')

    expect(await screen.findByRole('heading', { name: 'Không tìm thấy địa điểm' })).toBeTruthy()
    expect(screen.getByRole('link', { name: /Khám phá/ }).getAttribute('href')).toBe('/explore')
  })

  it('offers a retry when the service is unavailable', async () => {
    getPlace.mockRejectedValueOnce({ status: 503, message: 'x' }).mockResolvedValueOnce(A)
    open(A.id)

    expect(await screen.findByText('Không tải được dữ liệu')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    expect(await screen.findByRole('heading', { name: 'Bảo tàng thử nghiệm' })).toBeTruthy()
    expect(getPlace).toHaveBeenCalledTimes(2)
  })
})
