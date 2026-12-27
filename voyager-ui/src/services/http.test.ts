import { describe, expect, it, vi } from 'vitest'
import type { InternalAxiosRequestConfig } from 'axios'

const expire = vi.fn()
vi.mock('@/services/tokenStore', () => ({
  tokenStore: { get: async () => 'abc', expire: () => expire() },
}))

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

  it('forgets the signed-in user when the API rejects the token', async () => {
    const { AxiosError } = await import('axios')
    const call = http.get('/users/me', {
      adapter: async (config) => {
        throw new AxiosError('x', 'ERR', config, null, {
          data: {},
          status: 401,
          statusText: 'Unauthorized',
          headers: {},
          config,
        })
      },
    })

    await expect(call).rejects.toMatchObject({ status: 401 })
    expect(expire).toHaveBeenCalled()
  })

  it('keeps the business code and the retry time', async () => {
    const { AxiosError } = await import('axios')
    const call = http.put('/users/me/username', undefined, {
      adapter: async (config) => {
        throw new AxiosError('x', 'ERR', config, null, {
          data: { code: 'USERNAME_COOLDOWN', availableAt: '2027-01-20T00:00:00Z' },
          status: 409,
          statusText: 'Conflict',
          headers: {},
          config,
        })
      },
    })

    await expect(call).rejects.toMatchObject({
      code: 'USERNAME_COOLDOWN',
      availableAt: '2027-01-20T00:00:00Z',
    })
  })

  it('keeps the field errors and the current revision (trip-service)', async () => {
    const { AxiosError } = await import('axios')
    const call = http.patch(
      '/trips/t1',
      {},
      {
        adapter: async (config) => {
          throw new AxiosError('x', 'ERR', config, null, {
            data: {
              code: 'VALIDATION',
              errors: [{ field: 'name', code: 'SIZE' }],
              currentRevision: 7,
            },
            status: 400,
            statusText: 'Bad Request',
            headers: {},
            config,
          })
        },
      },
    )

    await expect(call).rejects.toMatchObject({
      errors: [{ field: 'name', code: 'SIZE' }],
      currentRevision: 7,
    })
  })

  it('turns a failed call into an ApiError with its status', async () => {
    const call = http.get('/users/me', {
      adapter: async () => Promise.reject(new Error('offline')),
    })

    await expect(call).rejects.toMatchObject({ status: 0 })
  })
})
