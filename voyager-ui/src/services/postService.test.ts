import { describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { messageService } from '@/services/messageService'
import { postService } from '@/services/postService'

vi.mock('@/services/http', () => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

describe('postService', () => {
  it('calls the four post routes', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: 'made' })
    vi.mocked(http.get).mockResolvedValue({ data: 'read' })
    vi.mocked(http.put).mockResolvedValue({ data: 'changed' })
    vi.mocked(http.delete).mockResolvedValue({})
    const create = { clientPostId: 'c', text: 't', visibility: 'ONLY_ME' as const }
    const update = { version: 2, text: 't', visibility: 'PUBLIC' as const, attachmentIds: ['a'] }

    await expect(postService.create(create)).resolves.toBe('made')
    await expect(postService.get('a/b')).resolves.toBe('read')
    await expect(postService.update('p1', update)).resolves.toBe('changed')
    await postService.remove('p1')

    expect(http.post).toHaveBeenCalledWith('/posts', create)
    expect(http.get).toHaveBeenCalledWith('/posts/a%2Fb')
    expect(http.put).toHaveBeenCalledWith('/posts/p1', update)
    expect(http.delete).toHaveBeenCalledWith('/posts/p1')
  })

  it('retries, discards and narrows a post', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: 'again' })
    vi.mocked(http.put).mockResolvedValue({ data: 'narrowed' })
    vi.mocked(http.delete).mockResolvedValue({})

    await expect(postService.retryPublishing('p1')).resolves.toBe('again')
    await postService.discardPublishing('p1')
    await expect(postService.narrow('p1', 'ONLY_ME')).resolves.toBe('narrowed')

    expect(http.post).toHaveBeenLastCalledWith('/posts/p1/publishing')
    expect(http.delete).toHaveBeenLastCalledWith('/posts/p1/publishing')
    expect(http.put).toHaveBeenLastCalledWith('/posts/p1/visibility', { visibility: 'ONLY_ME' })
  })

  it('asks for the people of a post', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: { items: ['an'] } })
    await expect(postService.people('p1', 'an')).resolves.toEqual(['an'])
    expect(http.post).toHaveBeenLastCalledWith('/posts/p1/people', { q: 'an' })
  })

  it('asks cards in one call and sends a card into a conversation', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { items: ['card'] } })
    vi.mocked(http.post).mockResolvedValue({ data: {} })

    await expect(postService.cards(['a', 'b'])).resolves.toEqual(['card'])
    await messageService.sharePost('c/1', 'k', '', 'p1')

    expect(http.get).toHaveBeenLastCalledWith('/posts/cards', { params: { ids: 'a,b' } })
    expect(http.post).toHaveBeenLastCalledWith('/conversations/c%2F1/messages', {
      clientMessageId: 'k',
      text: '',
      sharedPostId: 'p1',
    })
  })

  it('asks for upload links, one per file', async () => {
    vi.mocked(http.post).mockResolvedValue({ data: { items: ['slot'] } })
    const files = [{ kind: 'IMAGE' as const, contentType: 'image/png', size: 3 }]

    await expect(postService.requestUploads(files)).resolves.toEqual(['slot'])
    expect(http.post).toHaveBeenCalledWith('/posts/attachments', { files })
  })
})
