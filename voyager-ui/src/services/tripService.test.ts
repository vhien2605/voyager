import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { tripService } from '@/services/tripService'
import type { TripInput } from '@/types/trip'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), post: vi.fn() } }))

const get = vi.mocked(http.get)
const post = vi.mocked(http.post)

describe('tripService', () => {
  beforeEach(() => vi.resetAllMocks())

  it('lists one tab of trips by page', async () => {
    get.mockResolvedValue({ data: { items: [], page: 2, size: 20, total: 0 } })

    const page = await tripService.listTrips('HISTORY', 2)

    expect(get).toHaveBeenCalledWith('/trips', { params: { tab: 'HISTORY', page: 2 } })
    expect(page.page).toBe(2)
  })

  it('reads one trip by an encoded id', async () => {
    get.mockResolvedValue({ data: { id: 'a/b', name: 'Hội An 2 ngày' } })

    const trip = await tripService.getTrip('a/b')

    expect(get).toHaveBeenCalledWith('/trips/a%2Fb')
    expect(trip.name).toBe('Hội An 2 ngày')
  })

  it('creates a trip from the form input', async () => {
    const input: TripInput = {
      name: 'Hội An 2 ngày',
      description: null,
      startDate: '2027-01-26',
      endDate: '2027-01-27',
      travelers: 2,
      budgetVnd: null,
      goals: ['CULTURE'],
      goalNote: null,
      destinations: [{ kind: 'DESTINATION', code: 'HOI_AN' }],
    }
    post.mockResolvedValue({ data: { id: 't1', ...input } })

    const trip = await tripService.createTrip(input)

    expect(post).toHaveBeenCalledWith('/trips', input)
    expect(trip.id).toBe('t1')
  })

  it('reads every province and destination from the place catalogue', async () => {
    const regions = { provinces: [{ code: 'DA_NANG', name: 'Đà Nẵng' }], destinations: [] }
    get.mockResolvedValue({ data: regions })

    expect(await tripService.getRegions()).toEqual(regions)
    expect(get).toHaveBeenCalledWith('/places/regions')
  })
})
