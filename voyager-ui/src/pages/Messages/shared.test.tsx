import { cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { testPost } from '@/components/post/testPost'
import {
  bubbles,
  fakeApp,
  fakeServer,
  notice,
  row,
  settle,
  start,
} from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { postService } from '@/services/postService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import { quoteWords } from '@/utils/chat'

vi.mock('@/services/messageService', () => ({
  messageService: {
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    getMessage: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    send: vi.fn(),
    recall: vi.fn(),
  },
}))
vi.mock('@/services/postService', () => ({ postService: { cards: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getNotifications: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/presenceService', () => ({
  presenceService: { getPresence: vi.fn(async () => []), getMine: vi.fn(async () => true) },
}))

const service = vi.mocked(messageService)
const posts = vi.mocked(postService)
let server: ReturnType<typeof fakeServer>
let app: ReturnType<typeof fakeApp>

const found = (id: string) => ({
  id,
  available: true,
  post: testPost({ id, text: `Chữ của ${id}` }),
})
/** Một tin mang thẻ bài; máy chủ đánh dấu `POST` ở dòng cuối và trích dẫn. */
const share = (postId: string, text = '') => {
  const { seq } = server.write('c1', text)
  server.get('c1').messages.at(-1)!.sharedPostId = postId
  return seq
}
const card = () => screen.queryByRole('link', { name: /Minh Anh/ })

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  server = fakeServer(service)
  app = fakeApp(
    vi.mocked(realtimeService),
    vi.mocked(notificationService),
    vi.mocked(socialService),
  )
  server.add('c1')
  posts.cards.mockImplementation(async (ids) => ids.map(found))
})
afterEach(() => {
  cleanup()
  vi.useRealTimers()
})

describe('a shared post in the chat', () => {
  it('shows names in place of the numbers of the mentioned people', async () => {
    posts.cards.mockImplementation(async (ids) =>
      ids.map((id) => {
        const { author } = testPost()
        const post = testPost({
          id,
          text: 'Đi cùng @[1] và @[2]',
          mentions: [{ number: 1, person: author }],
        })
        return { id, available: true, post }
      }),
    )
    share('p1')
    await start('/messages/c1')
    expect(card()!.textContent).toContain('Đi cùng Minh Anh và @[2]')
  })

  it('asks all cards on the screen in one call and shows person, text and picture', async () => {
    posts.cards.mockImplementation(async (ids) =>
      ids.map((id) => {
        const answer = found(id)
        if (id === 'p1') {
          answer.post.attachments = [
            {
              id: 'f',
              kind: 'IMAGE',
              status: 'READY',
              small: 'http://cdn.test/f/480.jpg',
            } as never,
          ]
        }
        return answer
      }),
    )
    share('p1')
    share('p2', 'xem bài này')
    share('p1')
    await start('/messages/c1')

    expect(posts.cards.mock.calls).toEqual([[['p1', 'p2']]])
    const links = screen.getAllByRole('link', { name: /Minh Anh/ })
    expect(links.map((it) => it.getAttribute('href'))).toEqual([
      '/posts/p1',
      '/posts/p2',
      '/posts/p1',
    ])
    expect(links[0].textContent).toContain('Chữ của p1')
    expect(links[0].querySelector('img')!.getAttribute('src')).toBe('http://cdn.test/f/480.jpg')
    // Tin chỉ có thẻ không có bong bóng rỗng.
    expect(bubbles()[0].textContent).toBe('bài viết được chia sẻ')
    expect(bubbles()[1].textContent).toBe('xem bài này')
  })

  it('asks at most 20 cards per call', async () => {
    for (let i = 0; i < 21; i++) share(`p${i}`)
    await start('/messages/c1')
    expect(posts.cards.mock.calls.map(([ids]) => ids.length)).toEqual([20, 1])
  })

  it('remembers the answers and asks only for a new id', async () => {
    share('p1')
    await start('/messages/c1')
    share('p1')
    share('p2')
    await app.signal('c1', 3)
    await settle()
    expect(posts.cards.mock.calls).toEqual([[['p1']], [['p2']]])
  })

  it('shows only the sentence for a post I cannot see', async () => {
    posts.cards.mockResolvedValue([{ id: 'p1', available: false, post: null }])
    share('p1')
    await start('/messages/c1')
    expect(screen.getByText('Bài viết không còn xem được')).toBeTruthy()
    expect(card()).toBeNull()
  })

  it('keeps the words and offers another try when the call failed', async () => {
    posts.cards.mockRejectedValueOnce({ status: 503 })
    share('p1', 'xem bài này')
    await start('/messages/c1')
    expect(bubbles()[0].textContent).toBe('xem bài này')
    const message = within(bubbles()[0].closest('li')!)
    fireEvent.click(message.getByRole('button', { name: 'Thử lại' }))
    await settle()
    expect(card()!.textContent).toContain('Chữ của p1')
  })

  it('drops the card of a recalled message', async () => {
    const seq = share('p1')
    await start('/messages/c1')
    expect(card()).toBeTruthy()
    server.recall('c1', seq)
    await app.emit('chat.changed', { conversationId: 'c1', seq })
    await settle()
    expect(card()).toBeNull()
  })

  it('says so in the list of conversations when there is no text', async () => {
    share('p1')
    const list = service.getConversations.getMockImplementation()!
    service.getConversations.mockImplementation(async (cursor) => {
      const page = await list(cursor)
      page.items[0].lastMessage.attachment = 'POST'
      return page
    })
    await start('/messages')
    expect(row('Bình').textContent).toContain('Đã chia sẻ một bài viết')
  })

  it('says so in the list and the short notice for a message that just came', async () => {
    server.add('c2', 'chi', 1)
    server.write('c1', 'chào')
    await start('/messages/c2')
    const seq = share('p1')
    await app.signal('c1', seq)
    await settle()
    expect(row('Bình').textContent).toContain('Đã chia sẻ một bài viết')
    expect(notice()!.getAttribute('aria-label')).toContain('Đã chia sẻ một bài viết')
  })

  it('says so when I answer a message that only holds a card', async () => {
    share('p1')
    await start('/messages/c1')
    fireEvent.focus(bubbles()[0])
    fireEvent.click(screen.getByRole('button', { name: 'Trả lời' }))
    const bar = screen.getByRole('group', { name: /^Đang trả lời/ })
    expect(within(bar).getByText('Đã chia sẻ một bài viết')).toBeTruthy()
  })

  it('names a quoted message that only holds a card', () => {
    const quote = {
      seq: 1,
      senderId: 'binh',
      text: '',
      recalled: false,
      attachment: 'POST' as const,
    }
    expect(quoteWords(quote)).toBe('Đã chia sẻ một bài viết')
  })
})
