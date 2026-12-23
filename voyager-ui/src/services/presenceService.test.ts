import { describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { presenceService } from '@/services/presenceService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), put: vi.fn() } }))

describe('presenceService', () => {
  it('reads and saves whether friends may see me', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { visible: true } })
    vi.mocked(http.put).mockResolvedValue({ data: { visible: false } })

    await expect(presenceService.getVisible()).resolves.toBe(true)
    await expect(presenceService.setVisible(false)).resolves.toBe(false)

    expect(http.get).toHaveBeenCalledWith('/presence/me')
    expect(http.put).toHaveBeenCalledWith('/presence/me', { visible: false })
  })
})
