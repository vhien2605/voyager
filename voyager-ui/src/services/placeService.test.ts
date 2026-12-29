import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { placeService } from '@/services/placeService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn() } }))

const get = vi.mocked(http.get)

/** TC-033, phần getPlace. */
describe('placeService.getPlace', () => {
  beforeEach(() => vi.resetAllMocks())

  it('reads one place by its id', async () => {
    const id = '3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101'
    get.mockResolvedValue({ data: { id, name: 'Bãi biển Mỹ Khê' } })

    const place = await placeService.getPlace(id)

    expect(get).toHaveBeenCalledWith(`/places/${id}`)
    expect(place.name).toBe('Bãi biển Mỹ Khê')
  })

  it('encodes whatever the address bar holds', async () => {
    get.mockResolvedValue({ data: {} })

    await placeService.getPlace('a/../b')

    expect(get).toHaveBeenCalledWith('/places/a%2F..%2Fb')
  })
})

/** ADR-006: ảnh Google tải riêng, sau khi trang chi tiết đã hiện. */
describe('placeService.getProviderPhotos', () => {
  beforeEach(() => vi.resetAllMocks())

  it('reads the photos list of one place', async () => {
    const photo = { url: 'https://lh3/x', widthPx: 1, heightPx: 1, attributions: [] }
    get.mockResolvedValue({ data: { photos: [photo] } })

    const photos = await placeService.getProviderPhotos('a/b')

    expect(get).toHaveBeenCalledWith('/places/a%2Fb/provider-photos')
    expect(photos).toEqual([photo])
  })
})

/** TC-033, phần tìm kiếm: mọi bộ lọc đi qua query string, category lặp lại. */
describe('placeService.searchPlaces', () => {
  beforeEach(() => vi.resetAllMocks())

  it('sends the keyword and page as query parameters', async () => {
    get.mockResolvedValue({ data: { items: [], page: 1, size: 20, total: 0 } })

    const page = await placeService.searchPlaces({ q: 'hoi an', page: 1 })

    expect(get).toHaveBeenCalledTimes(1)
    const [url, config] = get.mock.calls[0]
    expect(url).toBe('/places')
    const params = config?.params as URLSearchParams
    expect(params.get('q')).toBe('hoi an')
    expect(params.get('page')).toBe('1')
    expect(page.total).toBe(0)
  })

  it('repeats category and sends province, destination and openNow', async () => {
    get.mockResolvedValue({ data: { items: [], page: 1, size: 20, total: 0 } })

    await placeService.searchPlaces({
      q: 'hoi an',
      categories: ['CULTURE', 'BEACH'],
      province: 'DA_NANG',
      destination: 'HOI_AN',
      openNow: true,
      page: 1,
    })

    const params = get.mock.calls[0][1]?.params as URLSearchParams
    expect(params.getAll('category')).toEqual(['CULTURE', 'BEACH'])
    expect(params.has('category[]')).toBe(false)
    expect(params.get('province')).toBe('DA_NANG')
    expect(params.get('destination')).toBe('HOI_AN')
    expect(params.has('area')).toBe(false)
    expect(params.get('openNow')).toBe('true')
    expect(params.toString()).toBe(
      'q=hoi+an&category=CULTURE&category=BEACH&province=DA_NANG&destination=HOI_AN&openNow=true&page=1',
    )
  })

  it('sends the 4-star filter and the rating order', async () => {
    get.mockResolvedValue({ data: { items: [], page: 0, size: 20, total: 0 } })

    await placeService.searchPlaces({ minRating: 4, sort: 'RATING' })

    const params = get.mock.calls[0][1]?.params as URLSearchParams
    expect(params.toString()).toBe('minRating=4&sort=RATING')
  })

  it('leaves out what was not given', async () => {
    get.mockResolvedValue({ data: { items: [], page: 0, size: 20, total: 0 } })

    await placeService.searchPlaces({})

    const params = get.mock.calls[0][1]?.params as URLSearchParams
    expect([...params.keys()]).toEqual([])
  })
})

describe('placeService.getPlaceFilters', () => {
  beforeEach(() => vi.resetAllMocks())

  it('reads the filter codes and labels', async () => {
    const filters = {
      categories: [{ code: 'CAFE', label: 'Cà phê' }],
      areas: [{ code: 'HOI_AN', label: 'Hội An' }],
      provinces: [{ code: 'DA_NANG', label: 'Thành phố Đà Nẵng' }],
      destinations: [{ code: 'HOI_AN', label: 'Hội An', province: 'DA_NANG' }],
    }
    get.mockResolvedValue({ data: filters })

    expect(await placeService.getPlaceFilters()).toEqual(filters)
    expect(get).toHaveBeenCalledWith('/places/filters')
  })
})
