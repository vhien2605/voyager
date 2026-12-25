import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { placeService } from '@/services/placeService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn() } }))

const get = vi.mocked(http.get)

/** TC-033, phần getPlace. Các hàm tìm kiếm và bộ lọc thuộc TASK-004, TASK-005. */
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
