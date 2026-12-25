import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ExplorePage } from '@/pages/Explore/ExplorePage'
import { placeService } from '@/services/placeService'
import type { PlacePage, PlaceSummary } from '@/types/place'

vi.mock('@/services/placeService', () => ({ placeService: { searchPlaces: vi.fn() } }))

const searchPlaces = vi.mocked(placeService.searchPlaces)

const OLD_TOWN: PlaceSummary = {
  id: '7e570000-0000-4000-8000-0000000000a1',
  name: 'Phố cổ Hội An',
  area: 'HOI_AN',
  categories: ['CULTURE', 'ATTRACTION'],
  thumbnailUrl: null,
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

/** TC-034 (a), (b), (c), phần tìm kiếm. Bộ lọc và (d) thuộc TASK-005. */
describe('ExplorePage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('(a) typing a keyword puts it in the URL and in the search', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()
    await screen.findByText('Phố cổ Hội An')

    fireEvent.change(screen.getByRole('searchbox', { name: 'Tìm địa điểm' }), {
      target: { value: 'hoi an' },
    })
    fireEvent.submit(screen.getByRole('search'))

    await screen.findByText('Phố cổ Hội An')
    expect(url()).toBe('/explore?q=hoi+an')
    expect(searchPlaces).toHaveBeenLastCalledWith({ q: 'hoi an', page: 0 })
  })

  it('reads the keyword and page from the URL it was opened with', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN], 21, 1))
    open('/explore?q=hoi%20an&page=1')

    await screen.findByText('Phố cổ Hội An')
    expect(searchPlaces).toHaveBeenCalledWith({ q: 'hoi an', page: 1 })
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
    open('/explore?q=zzz')

    await screen.findByText('Không tìm thấy địa điểm phù hợp')
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ bộ lọc' }))

    expect(url()).toBe('/explore')
    expect(screen.getByRole('searchbox', { name: 'Tìm địa điểm' })).toHaveProperty('value', '')
  })

  it('(c) a failed load offers retry while the search box stays', async () => {
    searchPlaces
      .mockRejectedValueOnce({ status: 503, message: 'down' })
      .mockResolvedValueOnce(page([OLD_TOWN]))
    open()

    await screen.findByText('Không tải được dữ liệu')
    expect(screen.getByRole('searchbox', { name: 'Tìm địa điểm' })).toBeTruthy()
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

  it('never shows ratings in any state', async () => {
    searchPlaces.mockResolvedValue(page([OLD_TOWN]))
    open()
    await screen.findByText('Phố cổ Hội An')

    expect(document.body.textContent).not.toMatch(/đánh giá|rating|sao/i)
  })
})
