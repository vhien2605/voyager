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
    await messageService.send('c1', 'k', 'ừ', 4)
    expect(post).toHaveBeenLastCalledWith('/conversations/c1/messages', {
      clientMessageId: 'k',
      text: 'ừ',
      replyToSeq: 4,
    })
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: '' })
    await messageService.recall('c1', 7)
    expect(del).toHaveBeenLastCalledWith('/conversations/c1/messages/7')
  })

  it('calls the list, number, mute, read and single message as agreed', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { count: 3 } })
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: '' })

    await messageService.getConversations()
    expect(get).toHaveBeenLastCalledWith('/conversations', { params: { cursor: undefined } })
    await messageService.getConversations('abc')
    expect(get).toHaveBeenLastCalledWith('/conversations', { params: { cursor: 'abc' } })
    expect(await messageService.getUnreadCount()).toBe(3)
    expect(get).toHaveBeenLastCalledWith('/conversations/unread-count')
    await messageService.getMessage('c1', 7)
    expect(get).toHaveBeenLastCalledWith('/conversations/c1/messages/7')
    await messageService.setMuted('c1', true)
    expect(put).toHaveBeenLastCalledWith('/conversations/c1/mute', { muted: true })
    await messageService.markRead('c1', 9)
    expect(put).toHaveBeenLastCalledWith('/conversations/c1/read', { seq: 9 })
  })

  it('sends the searched word in the body only', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: 'found' })

    expect(await messageService.search('đà nẵng')).toBe('found')
    expect(post).toHaveBeenLastCalledWith('/conversations/search', {
      q: 'đà nẵng',
      conversationId: undefined,
      cursor: undefined,
    })
    await messageService.search('50%', 'c1', 'trang2')
    expect(post).toHaveBeenLastCalledWith('/conversations/search', {
      q: '50%',
      conversationId: 'c1',
      cursor: 'trang2',
    })
  })
})
