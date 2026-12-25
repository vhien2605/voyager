import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'

vi.mock('@/services/messageService', () => ({
  messageService: {
    openDirect: vi.fn(),
    getConversations: vi.fn(),
    getUnreadCount: vi.fn(),
    getConversation: vi.fn(),
    getMessages: vi.fn(),
    getMessage: vi.fn(),
    send: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    recall: vi.fn(),
    getAttachments: vi.fn(),
  },
}))
vi.mock('@/services/notificationService', () => ({
  notificationService: { getUnreadCount: vi.fn(), getPage: vi.fn(), read: vi.fn() },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getRequests: vi.fn() } }))
vi.mock('@/services/realtimeService', () => ({ realtimeService: { connect: vi.fn() } }))

const service = vi.mocked(messageService)
let server: ReturnType<typeof h.fakeServer>
let app: ReturnType<typeof h.fakeApp>
const observer = () => IntersectionObserver as unknown as { show: (f?: () => boolean) => void }

describe('danh sách cuộc trò chuyện', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    server = h.fakeServer(service)
    app = h.fakeApp(
      vi.mocked(realtimeService),
      vi.mocked(notificationService),
      vi.mocked(socialService),
    )
  })
  afterEach(() => {
    cleanup()
    observer().show()
    vi.useRealTimers()
  })

  it('explains itself and leads to friends when there is no conversation yet', async () => {
    await h.start('/messages')

    expect(screen.getByText(/Bạn chưa có cuộc trò chuyện nào/)).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Đến danh sách bạn bè' })).toBeTruthy()
    expect(screen.queryByRole('navigation', { name: 'Danh sách tin nhắn' })).toBeNull()
  })

  it('invites to choose one and never opens one by itself', async () => {
    server.add('c1', 'binh', 1)
    server.write('c1')
    await h.start('/messages')
    await h.settle(1000)

    expect(screen.getByText('Chọn một cuộc trò chuyện để đọc và trả lời.')).toBeTruthy()
    expect(h.router.pathname).toBe('/messages')
    expect(service.getMessages).not.toHaveBeenCalled()
    expect(service.markRead).not.toHaveBeenCalled()
  })

  it('shows picture, name, last line with own prefix, time, unread and muted', async () => {
    server.add('c1', 'binh', 1)
    server.add('c2', 'chi', 1)
    server.write('c2', 'của tôi', 'me')
    server.write('c1', 'chưa đọc đâu')
    server.get('c1').muted = true
    server.add('c3', 'khoa', 1)
    server.get('c3').peer = h.person('khoa', null)
    await h.start('/messages')

    const [khoa, binh, chi] = h.rows()
    expect(khoa.textContent).toContain('Người dùng Voyager')
    expect(binh.textContent).toContain('Bình Trần')
    expect(binh.textContent).toContain('chưa đọc đâu')
    // Giờ của các tin giả là một ngày cũ: dòng chỉ ghi ngày, rê chuột thì thấy đủ.
    expect(within(binh).getByTitle(/^\d\d:\d\d \d\d\/\d\d\/\d{4}$/).textContent).toMatch(
      /^· \d\d\/\d\d(\/\d{4})?$/,
    )
    expect(binh.textContent).toContain('Chưa đọc')
    expect(within(binh).getByText('chưa đọc đâu').closest('.font-bold')).not.toBeNull()
    expect(within(binh).getByRole('img', { name: 'Đã tắt thông báo' })).toBeTruthy()
    expect(chi.textContent).toContain('Bạn: của tôi')
    expect(chi.textContent).not.toContain('Chưa đọc')
    expect(within(chi).queryByRole('img', { name: 'Đã tắt thông báo' })).toBeNull()
  })

  it('shows the green dot of a friend who is online and marks the open one', async () => {
    server.add('c1', 'binh', 1)
    server.add('c2', 'chi', 1)
    await h.start('/messages/c1')
    await app.emit('presence.snapshot', { known: true, online: ['chi'] })

    expect(within(h.row('Chi')).getByRole('img', { name: 'Đang online' })).toBeTruthy()
    expect(within(h.row('Bình')).queryByRole('img', { name: 'Đang online' })).toBeNull()
    expect(h.row('Bình').getAttribute('aria-current')).toBe('page')
    expect(h.row('Chi').getAttribute('aria-current')).toBeNull()

    await act(async () => void fireEvent.click(h.row('Chi')))
    await h.settle()

    expect(h.router).toMatchObject({ pathname: '/messages/c2', state: { fromList: true } })
    expect(h.row('Chi').getAttribute('aria-current')).toBe('page')
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Chi Lê')
  })

  it('loads more when scrolled to the end, and offers a retry when that fails', async () => {
    for (let i = 0; i < 45; i++) server.add(`n${i}`, `p${i}`, 1)
    observer().show(() => false)
    await h.start('/messages')
    expect(h.rows()).toHaveLength(20)

    service.getConversations.mockRejectedValueOnce({ status: 503 })
    await act(async () => observer().show(() => true))
    await h.settle()
    expect(h.rows()).toHaveLength(20)
    const retry = () => screen.getByRole('button', { name: /Thử tải thêm/ })
    observer().show(() => false)
    await act(async () => void fireEvent.click(retry()))
    await h.settle()
    expect(h.rows()).toHaveLength(40)
    await act(async () => observer().show(() => true))
    await h.settle()

    expect(h.rows()).toHaveLength(45)
    expect(new Set(h.rows().map((it) => it.getAttribute('href'))).size).toBe(45)
    expect(screen.queryByRole('button', { name: /Tải thêm/ })).toBeNull()
  })

  it('says when the list cannot be loaded and tries again', async () => {
    server.add('c1', 'binh', 1)
    service.getConversations.mockRejectedValue({ status: 503 })
    await h.start('/messages')

    expect(screen.getByRole('alert').textContent).toContain('Chưa tải được danh sách')
    expect(screen.queryByText(/Bạn chưa có cuộc trò chuyện nào/)).toBeNull()
    service.getConversations.mockImplementation(async () => server.list())
    await act(async () => void fireEvent.click(screen.getByRole('button', { name: 'Thử lại' })))
    await h.settle()

    expect(h.rows()).toHaveLength(1)
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('is where it was scrolled to after coming back', async () => {
    server.add('c1', 'binh', 1)
    await h.start('/messages')
    const scroller = () => screen.getByTestId('conversations')
    scroller().scrollTop = 120
    fireEvent.scroll(scroller())

    await h.navigateTo('/')
    await h.navigateTo('/messages')

    expect(scroller().scrollTop).toBe(120)
  })

  it('has its tab with the number of unread conversations on every page', async () => {
    server.add('c1', 'binh', 1)
    server.add('c2', 'chi', 1)
    server.write('c1')
    server.write('c2')
    await h.start('/')

    expect(h.tabLink().getAttribute('href')).toBe('/messages')
    expect(h.tabLink().getAttribute('aria-label')).toBe('Tin nhắn, 2 cuộc chưa đọc')
  })
})
