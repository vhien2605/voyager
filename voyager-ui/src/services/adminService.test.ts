import { describe, expect, it, vi } from 'vitest'
import { adminService } from '@/services/adminService'
import { http } from '@/services/http'

vi.mock('@/services/http', () => ({
  http: {
    get: vi.fn().mockResolvedValue({ data: 'page' }),
    put: vi.fn().mockResolvedValue({ data: 'put' }),
    delete: vi.fn().mockResolvedValue({ data: 'deleted' }),
  },
}))

describe('adminService', () => {
  it('calls the administration API', async () => {
    await expect(adminService.search('an', 1, 5)).resolves.toBe('page')
    expect(http.get).toHaveBeenCalledWith('/admin/users', {
      params: { q: 'an', page: 1, size: 5 },
    })
    await adminService.setLocked('u', true)
    expect(http.put).toHaveBeenCalledWith('/admin/users/u/status', { locked: true })
    await adminService.setRole('u', 'ADMIN', true)
    expect(http.put).toHaveBeenCalledWith('/admin/users/u/roles/ADMIN')
    await expect(adminService.setRole('u', 'ADMIN', false)).resolves.toBe('deleted')
    expect(http.delete).toHaveBeenCalledWith('/admin/users/u/roles/ADMIN')
  })
})
