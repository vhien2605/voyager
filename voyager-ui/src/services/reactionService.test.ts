import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { reactionService } from '@/services/reactionService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), put: vi.fn(), delete: vi.fn() } }))
const client = vi.mocked(http)

describe('reactionService', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    for (const call of [client.get, client.put, client.delete]) {
      call.mockResolvedValue({ data: 'trả lời' })
    }
  })

  it.each([
    ['post', '/posts/a%2Fb'],
    ['comment', '/comments/a%2Fb'],
  ] as const)('uses the addresses of a %s', async (type, at) => {
    const target = { type, id: 'a/b' }

    expect(await reactionService.put(target, 'LOVE')).toBe('trả lời')
    expect(await reactionService.remove(target)).toBe('trả lời')
    expect(await reactionService.people(target, 'HAHA', 'c1')).toBe('trả lời')

    expect(client.put.mock.calls).toEqual([[`${at}/reaction`, { kind: 'LOVE' }]])
    expect(client.delete.mock.calls).toEqual([[`${at}/reaction`]])
    expect(client.get.mock.calls).toEqual([
      [`${at}/reactions`, { params: { kind: 'HAHA', cursor: 'c1' } }],
    ])
  })
})
