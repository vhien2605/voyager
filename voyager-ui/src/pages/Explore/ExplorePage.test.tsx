import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ExplorePage } from '@/pages/Explore/ExplorePage'
import { placeService } from '@/services/placeService'
import type { PlacePage, PlaceSummary } from '@/types/place'

vi.mock('@/services/placeService', () => ({
  placeService: { searchPlaces: vi.fn(), getPlaceFilters: vi.fn() },
}))

const searchPlaces = vi.mocked(placeService.searchPlaces)
const getPlaceFilters = vi.mocked(placeService.getPlaceFilters)

const FILTERS = {
  categories: [
    { code: 'ATTRACTION', label: 'Điểm tham quan' },
    { code: 'RESTAURANT', label: 'Nhà hàng' },
    { code: 'CAFE', label: 'Cà phê' },
    { code: 'BEACH', label: 'Biển' },
    { code: 'CULTURE', label: 'Văn hoá' },
    { code: 'ENTERTAINMENT', label: 'Giải trí' },
    { code: 'HOTEL', label: 'Khách sạn' },
  ],
  areas: [
    { code: 'DA_NANG', label: 'Đà Nẵng' },
    { code: 'HOI_AN', label: 'Hội An' },
  ],
  provinces: [{ code: 'DA_NANG', label: 'Thành phố Đà Nẵng' }],
  destinations: [{ code: 'HOI_AN', label: 'Hội An', province: 'DA_NANG' }],
} as const

/** Tham số searchPlaces khi chỉ có các giá trị được nêu. */
function search(over: Partial<Parameters<typeof placeService.searchPlaces>[0]> = {}) {
  return {
    q: undefined,
    categories: [],
    province: undefined,
    destination: undefined,
    openNow: false,
    page: 0,
    ...over,
  }
}

const OLD_TOWN: PlaceSummary = {
  id: '7e570000-0000-4000-8000-0000000000a1',
  name: 'Phố cổ Hội An',
  area: 'HOI_AN',
  province: { code: 'DA_NANG', label: 'Thành phố Đà Nẵng' },
  destination: { code: 'HOI_AN', label: 'Hội An' },
  categories: ['CULTURE', 'ATTRACTION'],
  thumbnailUrl: null,
  dataSources: [],
  rating: null,
}

function page(items: PlaceSummary[], total = items.length, at = 0): PlacePage {
  return { items, page: at, size: 20, total }
}

/** Hiện URL hiện tại để test đọc được query string. */
function Location() {
  const { pathname, search } = useLocation()
  return <output aria-label="url">{pathname + search}</output>
}

function open(url = '/explore') {
  render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/explore" element={<ExplorePage />} />
        <Route path="/places/:placeId" element={<p>Trang chi tiết</p>} />
      </Routes>
      <Location />
    </MemoryRouter>,
  )
}

const url = () => screen.getByLabelText('url').textContent

/** TC-034: URL, bộ lọc, trạng thái rỗng, lỗi, thử lại, và tham số sai trong URL. */
describe('ExplorePage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    getPlaceFilters.mockResolvedValue(structuredClone(FILTERS) as never)
  })
  afterEach(cleanup)

  it('(a) keyword, category and area go into the URL and into the search', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()
    await screen.findByText('Phố cổ Hội An')

    fireEvent.change(screen.getByRole('searchbox', { name: 'Tìm địa điểm' }), {
      target: { value: 'hoi an' },
    })
    fireEvent.submit(screen.getByRole('search'))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=hoi+an')

    const filters = screen.getByRole('group', { name: 'Bộ lọc' })
    fireEvent.click(await within(filters).findByRole('checkbox', { name: 'Văn hoá' }))
    await screen.findByText('Phố cổ Hội An')
    fireEvent.click(within(filters).getByRole('radio', { name: 'Hội An' }))
    await screen.findByText('Phố cổ Hội An')

    expect(url()).toBe('/explore?q=hoi+an&category=CULTURE&destination=HOI_AN')
    expect(searchPlaces).toHaveBeenLastCalledWith(
      search({ q: 'hoi an', categories: ['CULTURE'], destination: 'HOI_AN' }),
    )
  })

  it('open now, a second category and unticking work through the URL', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open('/explore?category=CULTURE&page=2')
    const filters = screen.getByRole('group', { name: 'Bộ lọc' })
    expect(await within(filters).findByRole('checkbox', { name: 'Văn hoá' })).toHaveProperty(
      'checked',
      true,
    )
    expect(within(filters).getByRole('checkbox', { name: 'Biển' })).toHaveProperty('checked', false)

    fireEvent.click(within(filters).getByRole('checkbox', { name: 'Biển' }))
    await screen.findByText('Phố cổ Hội An')
    // Đổi bộ lọc thì về trang đầu.
    expect(url()).toBe('/explore?category=CULTURE&category=BEACH')

    fireEvent.click(within(filters).getByRole('checkbox', { name: 'Đang mở cửa' }))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?category=CULTURE&category=BEACH&openNow=true')
    expect(searchPlaces).toHaveBeenLastCalledWith(
      search({ categories: ['CULTURE', 'BEACH'], openNow: true }),
    )

    fireEvent.click(within(filters).getByRole('checkbox', { name: 'Văn hoá' }))
    await screen.findByText('Phố cổ Hội An')
    fireEvent.click(within(filters).getByRole('radio', { name: 'Tất cả khu vực' }))
    expect(url()).toBe('/explore?category=BEACH&openNow=true')
  })

  it('place-ingest TC-023: the OSM attribution sits under a list that holds an OSM place', async () => {
    searchPlaces.mockResolvedValue(
      page([OLD_TOWN, { ...OLD_TOWN, id: 'x', name: 'Quán OSM', dataSources: ['OSM'] }]),
    )
    open()
    await screen.findByText('Quán OSM')
    expect(screen.getByRole('link', { name: '© OpenStreetMap contributors' })).toBeTruthy()
  })

  it('place-ingest TC-023: no OSM attribution when no place in the list came from OSM', async () => {
    searchPlaces.mockResolvedValue(page([{ ...OLD_TOWN, dataSources: ['WIKIDATA'] }]))
    open()
    await screen.findByText('Phố cổ Hội An')
    expect(screen.queryByRole('link', { name: '© OpenStreetMap contributors' })).toBeNull()
  })

  it('still offers the filters when their list cannot be loaded', async () => {
    getPlaceFilters.mockRejectedValue({ status: 503, message: 'down' })
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()

    const filters = screen.getByRole('group', { name: 'Bộ lọc' })
    expect(await within(filters).findByRole('checkbox', { name: 'Văn hoá' })).toBeTruthy()
    expect(within(filters).getByRole('radio', { name: 'Tất cả khu vực' })).toBeTruthy()
    // place-coverage TC-003: danh sách dự phòng cũng có 3 danh mục mới, sau 7 danh mục cũ.
    const labels = within(filters)
      .getAllByRole('checkbox')
      .map((box) => box.closest('label')?.textContent?.trim())
    const hotel = labels.indexOf('Khách sạn')
    expect(labels.slice(hotel + 1, hotel + 4)).toEqual(['Thiên nhiên', 'Chợ', 'Làng bản'])
  })

  it('(d) a filter the API rejects is dropped and the keyword kept', async () => {
    searchPlaces
      .mockRejectedValueOnce({ status: 400, code: 'INVALID_FILTER', message: 'bad' })
      .mockResolvedValue(page([OLD_TOWN]))
    open('/explore?category=xyz&q=hue')

    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces).toHaveBeenCalledTimes(2)
    expect(searchPlaces.mock.calls[1][0]).toEqual(search({ q: 'hue' }))
    expect(url()).toBe('/explore?q=hue')
  })

  it('a bad page or keyword in the URL is dropped too', async () => {
    searchPlaces
      .mockRejectedValueOnce({ status: 400, code: 'INVALID_PAGE', message: 'bad' })
      .mockRejectedValueOnce({ status: 400, code: 'INVALID_QUERY', message: 'bad' })
      .mockResolvedValue(page([OLD_TOWN]))
    open('/explore?q=hoi+an&destination=HOI_AN&page=3')

    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces.mock.calls[1][0]).toEqual(search({ q: 'hoi an', destination: 'HOI_AN' }))
    expect(searchPlaces.mock.calls[2][0]).toEqual(search({ destination: 'HOI_AN' }))
    expect(url()).toBe('/explore?destination=HOI_AN')
  })

  it('reads the keyword and page from the URL it was opened with', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN], 21, 1))
    open('/explore?q=hoi%20an&page=1')

    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces).toHaveBeenCalledWith(search({ q: 'hoi an', page: 1 }))
    expect(screen.getByRole('searchbox', { name: 'Tìm địa điểm' })).toHaveProperty(
      'value',
      'hoi an',
    )
  })

  it('each result links to the place detail page and shows area and categories', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()

    const link = await screen.findByRole('link', { name: /Phố cổ Hội An/ })
    expect(link.getAttribute('href')).toBe(`/places/${OLD_TOWN.id}`)
    const card = within(link)
    expect(card.getByText('Hội An')).toBeTruthy()
    expect(card.getByText('Văn hoá')).toBeTruthy()
    expect(card.getByText('Điểm tham quan')).toBeTruthy()
    expect(screen.getByText('1 địa điểm')).toBeTruthy()
  })

  it('(b) no match shows the empty state and clearing goes back to /explore', async () => {
    searchPlaces.mockResolvedValue(page([], 0))
    open('/explore?q=zzz&category=CAFE&openNow=true')

    await screen.findByText('Không tìm thấy địa điểm phù hợp')
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ bộ lọc' }))

    expect(url()).toBe('/explore')
    expect(screen.getByRole('searchbox', { name: 'Tìm địa điểm' })).toHaveProperty('value', '')
    expect(
      within(screen.getByRole('group', { name: 'Bộ lọc' })).getByRole('checkbox', {
        name: 'Đang mở cửa',
      }),
    ).toHaveProperty('checked', false)
  })

  it('(c) a failed load offers retry while the search box and filters stay', async () => {
    searchPlaces
      .mockRejectedValueOnce({ status: 503, message: 'down' })
      .mockResolvedValueOnce(page([OLD_TOWN]))
    open()

    await screen.findByText('Không tải được dữ liệu')
    expect(screen.getByRole('searchbox', { name: 'Tìm địa điểm' })).toBeTruthy()
    expect(screen.getByRole('group', { name: 'Bộ lọc' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces).toHaveBeenCalledTimes(2)
  })

  it('pages forward and back through the URL', async () => {
    searchPlaces.mockImplementation(async ({ page: at = 0 }) =>
      page([{ ...OLD_TOWN, name: `Kết quả trang ${at}` }], 45, at),
    )
    open('/explore?q=hoi+an')

    await screen.findByText('Kết quả trang 0')
    expect(screen.getByRole('button', { name: 'Trang trước' })).toHaveProperty('disabled', true)
    expect(screen.getByText('Trang 1 / 3')).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }))
    await screen.findByText('Kết quả trang 1')
    expect(url()).toBe('/explore?q=hoi+an&page=1')

    fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }))
    await screen.findByText('Kết quả trang 2')
    expect(screen.getByRole('button', { name: 'Trang sau' })).toHaveProperty('disabled', true)

    fireEvent.click(screen.getByRole('button', { name: 'Trang trước' }))
    await screen.findByText('Kết quả trang 1')
  })

  it('a new keyword starts again from the first page', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open('/explore?q=hoi+an&page=2')
    await screen.findByText('Phố cổ Hội An')

    fireEvent.change(screen.getByRole('searchbox', { name: 'Tìm địa điểm' }), {
      target: { value: 'my khe' },
    })
    fireEvent.submit(screen.getByRole('search'))

    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=my+khe')
  })

  it('place-review TC-020: each card shows its rating and how many reviews it has', async () => {
    searchPlaces.mockResolvedValue(
      page([
        { ...OLD_TOWN, rating: { average: 4, count: 128 } },
        { ...OLD_TOWN, id: 'b', name: 'Chùa Cầu' },
      ]),
    )
    open()

    const rated = within(await screen.findByRole('link', { name: /Phố cổ Hội An/ }))
    expect(rated.getByText('4,0')).toBeTruthy()
    expect(rated.getByText('128 đánh giá')).toBeTruthy()
    const unrated = within(screen.getByRole('link', { name: /Chùa Cầu/ }))
    expect(unrated.getByText('Chưa có đánh giá')).toBeTruthy()
  })

  it('place-review: the 4-star filter and the order live in the URL next to the other filters', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open('/explore?q=pho&page=2')
    await screen.findByText('Phố cổ Hội An')
    const stars = screen.getByRole('button', { name: 'Từ 4 sao' })
    const order = screen.getByRole('combobox', { name: 'Sắp xếp' })
    expect(order).toHaveProperty('value', 'NAME')

    fireEvent.click(stars)
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho&minRating=4')

    fireEvent.change(order, { target: { value: 'RATING' } })
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho&minRating=4&sort=RATING')
    expect(searchPlaces).toHaveBeenLastCalledWith(
      search({ q: 'pho', minRating: 4, sort: 'RATING' }),
    )

    fireEvent.click(screen.getByRole('checkbox', { name: 'Biển' }))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho&category=BEACH&minRating=4&sort=RATING')

    fireEvent.click(screen.getByRole('button', { name: 'Từ 4 sao' }))
    fireEvent.change(screen.getByRole('combobox', { name: 'Sắp xếp' }), {
      target: { value: 'NAME' },
    })
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho&category=BEACH')
  })

  it('place-review: a shared link keeps the choice, unknown values are ignored', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open('/explore?minRating=4&sort=RATING')
    await screen.findByText('Phố cổ Hội An')
    expect(screen.getByRole('button', { name: 'Từ 4 sao' }).getAttribute('aria-pressed')).toBe(
      'true',
    )
    expect(screen.getByRole('combobox', { name: 'Sắp xếp' })).toHaveProperty('value', 'RATING')
    expect(searchPlaces).toHaveBeenCalledWith(search({ minRating: 4, sort: 'RATING' }))
    cleanup()
    searchPlaces.mockClear()

    open('/explore?minRating=3&sort=xyz')
    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces).toHaveBeenCalledWith(search())
    expect(screen.getByRole('combobox', { name: 'Sắp xếp' })).toHaveProperty('value', 'NAME')
  })

  it('place-review: when nothing reaches 4 stars the filter alone can be removed', async () => {
    searchPlaces.mockResolvedValueOnce(page([], 0)).mockResolvedValue(page([OLD_TOWN]))
    open('/explore?q=pho&minRating=4')

    await screen.findByText('Không có địa điểm nào từ 4 sao phù hợp')
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ lọc Từ 4 sao' }))

    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho')
  })

  it('place-ingest TC-020: the area group lists provinces and their destinations', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()
    await screen.findByText('Phố cổ Hội An')
    const filters = screen.getByRole('group', { name: 'Bộ lọc' })

    fireEvent.click(await within(filters).findByRole('radio', { name: 'Hội An' }))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?destination=HOI_AN')
    expect(searchPlaces).toHaveBeenLastCalledWith(search({ destination: 'HOI_AN' }))

    fireEvent.click(within(filters).getByRole('radio', { name: 'Thành phố Đà Nẵng' }))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?province=DA_NANG')
    expect(searchPlaces).toHaveBeenLastCalledWith(search({ province: 'DA_NANG' }))

    fireEvent.click(within(filters).getByRole('radio', { name: 'Tất cả khu vực' }))
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore')
    expect(searchPlaces).toHaveBeenLastCalledWith(search())
  })

  it('place-ingest TC-021: an old ?area= link is replaced by the new parameters', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open('/explore?area=HOI_AN&q=pho')
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho&destination=HOI_AN')
    expect(searchPlaces).toHaveBeenCalledTimes(1)
    expect(searchPlaces).toHaveBeenCalledWith(search({ q: 'pho', destination: 'HOI_AN' }))
    cleanup()

    open('/explore?area=DA_NANG')
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?province=DA_NANG')
    cleanup()

    open('/explore?area=QUANG_NAM&q=pho')
    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho')
  })

  it('a rejected region filter is dropped from the URL', async () => {
    searchPlaces
      .mockRejectedValueOnce({ status: 400, code: 'INVALID_FILTER', message: 'bad' })
      .mockResolvedValue(page([OLD_TOWN]))
    open('/explore?destination=XYZ&province=DA_NANG&q=pho')

    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=pho')
  })
})
