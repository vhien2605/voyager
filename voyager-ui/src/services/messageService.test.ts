import { afterEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { messageService } from '@/services/messageService'

describe('messageService', () => {
  afterEach(() => vi.restoreAllMocks())

  it('calls the conversation API as agreed', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: 'got' })
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: 'posted' })

    expect(await messageService.openDirect('u2')).toBe('posted')
    expect(post).toHaveBeenLastCalledWith('/conversations/direct', { userId: 'u2' })
    expect(await messageService.getConversation('c1')).toBe('got')
    expect(get).toHaveBeenLastCalledWith('/conversations/c1')
    await messageService.getMessages('c1', { before: 7 })
    expect(get).toHaveBeenLastCalledWith('/conversations/c1/messages', { params: { before: 7 } })
    await messageService.send('c1', 'k', ' chào ')
    expect(post).toHaveBeenLastCalledWith('/conversations/c1/messages', {
      clientMessageId: 'k',
      text: ' chào ',
    })
  })
})
