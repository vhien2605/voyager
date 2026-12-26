import { afterEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { userService } from '@/services/userService'

vi.mock('@/services/http', () => ({ http: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))

const post = vi.mocked(http.post)

describe('userService preferences', () => {
  it('writes the switch, the interests and the dismissed invite, each with its own call', async () => {
    vi.mocked(http.put).mockResolvedValue({ data: {} })

    await userService.setPersonalization(false)
    await userService.putInterests(['BEACH'])
    await userService.dismissInvite()

    expect(vi.mocked(http.put).mock.calls).toEqual([
      ['/users/me/preferences/personalization', { enabled: false }],
      ['/users/me/preferences/interests', { interests: ['BEACH'] }],
      ['/users/me/preferences/invite', { dismissed: true }],
    ])
  })
})

describe('userService.uploadAvatar', () => {
  afterEach(() => vi.unstubAllGlobals())

  const file = new File(['12345'], 'a.jpg', { type: 'image/jpeg' })
  const avatar = { status: 'PROCESSING' }

  it('asks for a ticket, sends the file to the storage, then confirms', async () => {
    post.mockResolvedValueOnce({ data: { ticketId: 't1', uploadUrl: 'http://s3/put' } })
    post.mockResolvedValueOnce({ data: avatar })
    const put = vi.fn().mockResolvedValue({ ok: true })
    vi.stubGlobal('fetch', put)

    await expect(userService.uploadAvatar(file)).resolves.toBe(avatar)

    expect(post).toHaveBeenNthCalledWith(1, '/users/me/avatar/tickets', {
      contentType: 'image/jpeg',
      contentLength: 5,
    })
    // Gọi thẳng kho ảnh, không kèm token của Voyager.
    expect(put).toHaveBeenCalledWith('http://s3/put', {
      method: 'PUT',
      headers: { 'Content-Type': 'image/jpeg' },
      body: file,
    })
    expect(post).toHaveBeenNthCalledWith(2, '/users/me/avatar/tickets/t1/confirm')
  })

  it('does not confirm a file the storage refused', async () => {
    post.mockReset()
    post.mockResolvedValueOnce({ data: { ticketId: 't1', uploadUrl: 'http://s3/put' } })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 403 }))

    await expect(userService.uploadAvatar(file)).rejects.toThrow('403')
    expect(post).toHaveBeenCalledTimes(1)
  })
})
