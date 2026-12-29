import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { PlaceDetailPage } from '@/pages/PlaceDetail/PlaceDetailPage'
import { placeService } from '@/services/placeService'
import { reviewService } from '@/services/reviewService'
import type { PlaceDetail } from '@/types/place'

vi.mock('@/services/placeService', () => ({
  placeService: { getPlace: vi.fn(), getProviderPhotos: vi.fn() },
}))
vi.mock('@/services/reviewService', () => ({ reviewService: { getRating: vi.fn() } }))
// Khối đánh giá có test riêng ở components/review.
vi.mock('@/components/review/ReviewSection', () => ({
  ReviewSection: ({ placeId }: { placeId: string }) => <section id="danh-gia">{placeId}</section>,
}))

const getPlace = vi.mocked(placeService.getPlace)
const getProviderPhotos = vi.mocked(placeService.getProviderPhotos)
const closedWeek = [2, 3, 4, 5, 6, 7].map((dayOfWeek) => ({ dayOfWeek, periods: [] }))

/** Fixture A, B, C của TC-011, ở dạng JSON của API. */
const A: PlaceDetail = {
  id: '7e570000-0000-4000-8000-0000000000a1',
  name: 'Bảo tàng thử nghiệm',
  description: 'Mô tả thử nghiệm',
  area: 'HOI_AN',
  province: { code: 'DA_NANG', label: 'Thành phố Đà Nẵng' },
  destination: { code: 'HOI_AN', label: 'Hội An' },
  address: '1 Đường Thử',
  website: null,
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
  dataSources: [],
  rating: null,
}
const B: PlaceDetail = {
  ...A,
  id: '7e570000-0000-4000-8000-0000000000b1',
  name: 'Khách sạn thử nghiệm',
  area: 'DA_NANG',
  destination: null,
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
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(reviewService.getRating).mockResolvedValue({ average: null, count: 0, criteria: [] })
  })
  afterEach(cleanup)

  it('place-review TC-020: the score under the name leads to the reviews', async () => {
    getPlace.mockResolvedValue(A)
    vi.mocked(reviewService.getRating).mockResolvedValue({ average: 4, count: 2, criteria: [] })
    open(A.id)

    const link = await screen.findByRole('link', { name: '4,0 ★ · 2 đánh giá' })
    expect(link.getAttribute('href')).toBe('#danh-gia')
    expect(screen.getByText(A.id)).toBeTruthy()
  })

  it('place-review: says there is no review yet, and the page stands without a score', async () => {
    getPlace.mockResolvedValue(A)
    open(A.id)
    expect(await screen.findByRole('link', { name: 'Chưa có đánh giá' })).toBeTruthy()
    cleanup()

    vi.mocked(reviewService.getRating).mockRejectedValue({ status: 503 })
    open(A.id)
    expect(await screen.findByRole('heading', { name: A.name })).toBeTruthy()
    expect(screen.queryByRole('link', { name: /đánh giá/ })).toBeNull()
  })

  it('place-ingest TC-022: empty description and address read neutrally; the website opens apart', async () => {
    getPlace.mockResolvedValue({
      ...B,
      description: null,
      address: null,
      website: 'https://a.vn',
    })
    open(B.id)
    await screen.findByRole('heading', { name: B.name })
    expect(screen.getByText('Chưa có mô tả')).toBeTruthy()
    expect(screen.getByText('Chưa có địa chỉ')).toBeTruthy()
    const link = screen.getByRole('link', { name: 'https://a.vn' })
    expect(link.getAttribute('href')).toBe('https://a.vn')
    expect(link.getAttribute('target')).toBe('_blank')
    expect(link.getAttribute('rel')).toBe('noopener noreferrer')
  })

  it('place-ingest TC-022: no website row without a website, and never a non-http link', async () => {
    getPlace.mockResolvedValue({ ...A, website: 'javascript:alert(1)' })
    open(A.id)
    await screen.findByRole('heading', { name: A.name })
    expect(screen.queryByText('Website')).toBeNull()
    expect(screen.queryByText('javascript:alert(1)')).toBeNull()
  })

  it.each([
    [['OSM'] as const, true],
    [['WIKIDATA'] as const, false],
    [[] as const, false],
  ])('place-ingest TC-023: sources %j show the OSM attribution: %s', async (sources, shown) => {
    getPlace.mockResolvedValue({ ...A, dataSources: [...sources] })
    open(A.id)
    await screen.findByRole('heading', { name: A.name })
    const link = screen.queryByRole('link', { name: '© OpenStreetMap contributors' })
    expect(link !== null).toBe(shown)
  })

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

  describe('TC-037 ảnh Google', () => {
    const cafe: PlaceDetail = { ...C, providerPhotosAvailable: true }
    const googlePhoto = (n: number) => ({
      url: `https://lh3.example/P${n}`,
      widthPx: 1280,
      heightPx: 960,
      attributions: [{ displayName: 'Trần B', uri: 'https://maps.google.com/x' }],
    })

    it('(a) never asks for Google photos when the place has none', async () => {
      getPlace.mockResolvedValue(C)
      open(C.id)

      await screen.findByRole('heading', { name: C.name })
      expect(getProviderPhotos).not.toHaveBeenCalled()
    })

    it('(b) shows the page first, then the Google photos with their attribution', async () => {
      let resolve: (photos: ReturnType<typeof googlePhoto>[]) => void = () => {}
      getProviderPhotos.mockReturnValue(new Promise((r) => (resolve = r)))
      getPlace.mockResolvedValue(cafe)
      open(cafe.id)

      await screen.findByRole('heading', { name: cafe.name })
      expect(getProviderPhotos).toHaveBeenCalledWith(cafe.id)
      expect(screen.queryByText(/Trần B/)).toBeNull()

      resolve([googlePhoto(1), googlePhoto(2)])

      const credits = await screen.findAllByRole('link', { name: 'Trần B' })
      expect(credits).toHaveLength(2)
      credits.forEach((link) => expect(link.getAttribute('href')).toBe('https://maps.google.com/x'))
      expect(screen.getAllByText(/^Ảnh:/)).toHaveLength(2)
      const images = screen.getAllByRole('img', { name: cafe.name })
      expect(images.map((img) => img.getAttribute('src'))).toEqual([
        'https://lh3.example/P1',
        'https://lh3.example/P2',
      ])
    })

    it('(c) keeps the default photo and says nothing when Google fails', async () => {
      getProviderPhotos.mockRejectedValue({ status: 503 })
      getPlace.mockResolvedValue(cafe)
      open(cafe.id)

      await screen.findByRole('heading', { name: cafe.name })
      await vi.waitFor(() => expect(getProviderPhotos).toHaveBeenCalled())
      const img = screen.getByRole('img', { name: cafe.name })
      expect(img.getAttribute('src')).toBe(DEFAULT_PHOTOS.CAFE)
      expect(screen.queryByText(/Ảnh:/)).toBeNull()
      expect(screen.queryByText(/lỗi|Không tải được/i)).toBeNull()
    })

    it('attribution without a link is plain text, and a broken Google image falls back', async () => {
      getProviderPhotos.mockResolvedValue([
        { ...googlePhoto(1), attributions: [{ displayName: 'Lê C', uri: null }] },
      ])
      getPlace.mockResolvedValue(cafe)
      open(cafe.id)

      expect(
        await screen.findByText(
          (_, el) => el?.tagName === 'FIGCAPTION' && el.textContent === 'Ảnh: Lê C',
        ),
      ).toBeTruthy()
      expect(screen.queryByRole('link', { name: 'Lê C' })).toBeNull()

      fireEvent.error(screen.getByRole('img', { name: cafe.name }))
      expect(screen.getByRole('img', { name: cafe.name }).getAttribute('src')).toBe(
        DEFAULT_PHOTOS.CAFE,
      )
      expect(screen.queryByText(/Ảnh:/)).toBeNull()
    })
  })
})
