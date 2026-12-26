/** Bố cục theo Messenger: khung luôn còn, đầu khung tin, cột thông tin, cụm bong bóng. */
import { cleanup, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'

vi.mock('@/services/messageService', () => ({
  messageService: {
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    getMessage: vi.fn(),
    send: vi.fn(),
    recall: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    getAttachments: vi.fn(),
    search: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))

const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
const observer = () => IntersectionObserver as unknown as { show: (f?: () => boolean) => void }

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  server = h.fakeServer(service)
  h.fakeApp(vi.mocked(realtimeService), vi.mocked(notificationService), vi.mocked(socialService))
})
afterEach(() => {
  cleanup()
  observer().show()
  vi.useRealTimers()
})

const panel = () => screen.getByRole('complementary', { name: 'Thông tin' })

describe('khung tin nhắn theo Messenger', () => {
  it('keeps the list column, with one create button, when there is no conversation', async () => {
    await h.start('/messages')

    expect(screen.getByRole('heading', { name: 'Tin nhắn' })).toBeTruthy()
    expect(screen.getByText('Chưa có tin nhắn nào.')).toBeTruthy()
    expect(screen.getByRole('searchbox', { name: 'Tìm trong tin nhắn' })).toBeTruthy()
    expect(screen.getAllByRole('button', { name: 'Tạo nhóm' })).toHaveLength(1)
  })

  it('searches this conversation from the header of the chat', async () => {
    server.add('c1', 'binh', 1)
    server.write('c1')
    await h.start('/messages/c1')
    await c.click(screen.getByRole('button', { name: 'Tìm tin nhắn trong cuộc này' }))

    expect(document.activeElement).toBe(
      screen.getByRole('searchbox', { name: 'Tìm trong tin nhắn' }),
    )
    expect(screen.getByText(/^Đang tìm trong/).textContent).toBe('Đang tìm trong Bình Trần')
  })

  it('shows the other person and a profile link instead of a member list', async () => {
    server.add('c1', 'binh', 1)
    server.write('c1')
    await h.start('/messages/c1')

    const link = within(panel()).getByRole('link', { name: 'Trang cá nhân' })
    expect(link.getAttribute('href')).toMatch(/^\/u\//)
    expect(within(panel()).queryByText('Thành viên')).toBeNull()
    expect(within(panel()).queryByText('(bạn)')).toBeNull()
    const sections = [...panel().querySelectorAll('details')]
    expect(sections.map((it) => [it.querySelector('h2')!.textContent, it.open])).toEqual([
      ['Ảnh và video đã gửi', true],
    ])
  })

  it('rounds a run of messages from one person as one block', async () => {
    server.add('c1', 'binh', 1)
    server.write('c1')
    server.write('c1')
    server.write('c1')
    await h.start('/messages/c1')
    const all = h.bubbles().map((it) => it.className)
    const [first, middle, last] = [all[0], all[1], all.at(-1)!]

    expect(first).not.toContain('rounded-tl-sm')
    expect(first).toContain('rounded-bl-sm')
    expect(middle).toContain('rounded-tl-sm')
    expect(middle).toContain('rounded-bl-sm')
    expect(last).toContain('rounded-tl-sm')
    expect(last).not.toContain('rounded-bl-sm')
    for (const it of [first, middle, last]) expect(it).not.toContain('shadow-soft')
  })
})
