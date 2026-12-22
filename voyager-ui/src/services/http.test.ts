import { describe, expect, it, vi } from 'vitest'
import type { InternalAxiosRequestConfig } from 'axios'

vi.mock('@/services/tokenStore', () => ({ tokenStore: { get: async () => 'abc' } }))

const { http } = await import('@/services/http')

describe('http', () => {
  it('attaches the access token to API calls', async () => {
    let sent: InternalAxiosRequestConfig | undefined
    await http.get('/users/me', {
      adapter: async (config) => {
        sent = config
        return { data: {}, status: 200, statusText: 'OK', headers: {}, config }
      },
    })

    expect(sent?.headers.Authorization).toBe('Bearer abc')
    expect(sent?.baseURL).toBe('/api')
  })

  it('turns a failed call into an ApiError with its status', async () => {
    const call = http.get('/users/me', {
      adapter: async () => Promise.reject(new Error('offline')),
    })

    await expect(call).rejects.toMatchObject({ status: 0 })
  })
})
