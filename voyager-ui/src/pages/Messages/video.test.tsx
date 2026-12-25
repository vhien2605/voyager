import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import axios from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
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
    recall: vi.fn(),
    markRead: vi.fn(),
    setMuted: vi.fn(),
    requestUploads: vi.fn(),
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
let pictures: ReturnType<typeof h.fakePictures>
let videos: ReturnType<typeof h.fakeVideos>
/** Các lần PUT; `instant` false thì đứng chờ. */
let puts: { timeout: number; signal: AbortSignal }[]
let instant: boolean

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  puts = []
  instant = true
  vi.spyOn(axios, 'put').mockImplementation(((
    _url: string,
    _file: File,
    config: (typeof puts)[number],
  ) => {
    const waiting = c.deferred<object>()
    puts.push(config)
    config.signal.addEventListener('abort', () => waiting.reject(new Error('huỷ')))
    if (instant) waiting.resolve({})
    return waiting.promise
  }) as never)
  pictures = h.fakePictures()
  videos = h.fakeVideos(pictures)
  server = h.fakeServer(service)
  app = h.fakeApp(
    vi.mocked(realtimeService),
    vi.mocked(notificationService),
    vi.mocked(socialService),
  )
})
afterEach(async () => {
  cleanup()
  await h.hidden(false)
  ;(IntersectionObserver as unknown as { show: () => void }).show()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  vi.useRealTimers()
  sessionStorage.clear()
  localStorage.clear()
})

async function open() {
  server.add('c1')
  server.write('c1', 'chào')
  return h.start('/messages/c1')
}
const input = () => document.querySelector<HTMLInputElement>('input[type="file"]')!
const pick = async (...files: File[]) => {
  await act(async () => void fireEvent.change(input(), { target: { files } }))
  await h.settle()
}
const button = (name: string | RegExp) => screen.queryByRole('button', { name })
const tray = (name = 'Video sắp gửi') => screen.queryByRole('group', { name })
const sendVideo = async (name = 'phim', options = {}) => {
  await pick(videos.file(name, options))
  await c.click(button('Gửi')!)
  await h.settle()
}
const changed = async (seq: number, id = 'c1') => {
  await app.emit('chat.changed', { conversationId: id, seq })
  await h.settle()
}
const playButtons = () => screen.queryAllByRole('button', { name: /^Phát video/ })
const players = () => [...document.querySelectorAll<HTMLVideoElement>('video[data-player]')]
const fire = async (video: Element, type: string) => {
  await act(async () => void fireEvent(video, new Event(type)))
  await h.settle()
}
/** Một video đã xử lý xong của người kia, là tin cuối. */
async function ready() {
  await open()
  const { seq } = server.writeVideo('c1')
  server.process('c1', seq, 1)
  await app.signal('c1', seq)
  await h.settle()
  return seq
}
/** Bấm phát và để video đang chạy ở giây `at`. */
async function watch(at = 0) {
  await c.click(playButtons().at(-1)!)
  const video = players().at(-1)!
  await fire(video, 'play')
  await fire(video, 'canplay')
  video.currentTime = at
  await fire(video, 'timeupdate')
  return video
}
const SRC = (seq: number, e: number) => `http://cdn.test/voyager-chat/c1-${seq}-v/720.mp4?e=${e}`

describe('chọn và kiểm', () => {
  it('takes pictures or one video with one button', async () => {
    await open()

    expect(button('Thêm ảnh hoặc video')).not.toBeNull()
    expect(input().accept).toBe(
      'image/jpeg,image/png,image/webp,video/mp4,video/quicktime,video/webm',
    )
    await act(
      async () => void fireEvent.dragOver(c.scroll(), { dataTransfer: { types: ['Files'] } }),
    )
    expect(screen.queryByText('Thả ảnh hoặc video vào đây')).not.toBeNull()
  })

  it('refuses a video next to pictures and keeps them', async () => {
    await open()
    await pick(pictures.file('p1'))
    await pick(videos.file('phim'))

    const group = tray('Ảnh sắp gửi')!
    expect(group.textContent).toContain('phim: Mỗi tin chỉ có ảnh hoặc một video')
    expect(group.querySelectorAll('img')).toHaveLength(1)
    expect(group.querySelector('video')).toBeNull()
  })

  it('refuses a picture or a second video next to a video, which stays', async () => {
    await open()
    await pick(videos.file('phim'))
    await pick(pictures.file('p1'), videos.file('phim2'))

    const group = tray()!
    expect(group.textContent).toContain('p1: Mỗi tin chỉ có ảnh hoặc một video')
    expect(group.textContent).toContain('phim2: Mỗi tin chỉ có ảnh hoặc một video')
    expect(group.querySelectorAll('img')).toHaveLength(0)
    expect(group.querySelectorAll('video')).toHaveLength(1)
    expect(group.querySelector('video')!.getAttribute('src')).toMatch(/^blob:phim#/)
  })

  it.each([
    ['another video type', { type: 'video/x-matroska' }, 'Chỉ nhận video MP4, MOV hoặc WebM'],
    ['more than 100 MB', { size: 104_857_601 }, 'Quá 100 MB'],
    ['181 seconds', { clip: { width: 640, height: 360, duration: 181 } }, 'Dài hơn 3 phút'],
  ])('refuses %s before any request', async (_, options, reason) => {
    await open()
    await pick(videos.file('phim', options))

    expect(tray()?.textContent ?? tray('Ảnh sắp gửi')!.textContent).toContain(`phim: ${reason}`)
    await c.click(button('Gửi')!)
    expect(service.requestUploads).not.toHaveBeenCalled()
  })

  it.each([
    ['100 MB and 180.9 seconds', { size: 104_857_600, clip: clip(180.9) }],
    ['a file the browser cannot read', { clip: 'broken' as const }],
    ['an endless duration', { type: 'video/webm', clip: clip(Infinity) }],
  ])('accepts %s', async (_, options) => {
    await open()
    await sendVideo('phim', options)

    expect(service.requestUploads.mock.calls[0][1]).toEqual([
      expect.objectContaining({ kind: 'VIDEO' }),
    ])
  })

  it('accepts a file the browser says nothing about for 5 seconds', async () => {
    await open()
    await pick(videos.file('phim', { clip: 'silent' }))
    await c.click(button('Gửi')!)
    await h.settle(4000)
    expect(service.requestUploads).not.toHaveBeenCalled()

    await h.settle(1000)
    await c.click(button('Gửi')!)
    await h.settle()
    expect(service.requestUploads).toHaveBeenCalledTimes(1)
  })

  it('shows name and size when the browser cannot show the file', async () => {
    await open()
    await pick(videos.file('phim.mov', { type: 'video/quicktime', clip: 'broken' }))

    expect(tray()!.querySelector('video')).toBeNull()
    expect(tray()!.textContent).toContain('phim.mov')
    expect(tray()!.textContent).toContain('4,8 MB')
    await c.click(button('Bỏ video')!)
    expect(tray()).toBeNull()
    expect(pictures.revoked).toHaveLength(1)
  })
})

function clip(duration: number) {
  return { width: 640, height: 360, duration }
}

describe('gửi', () => {
  it('uploads for up to 30 minutes with progress, and can be cancelled', async () => {
    instant = false
    await open()
    await sendVideo()

    expect(c.scroll().textContent).toContain('Đang tải video lên… 0%')
    expect(screen.queryByRole('progressbar', { name: 'Tải video lên' })).not.toBeNull()
    expect(c.scroll().querySelector('video')!.getAttribute('src')).toMatch(/^blob:phim#/)
    expect(playButtons()).toHaveLength(0)
    expect(puts[0].timeout).toBe(1_800_000)

    await c.click(button('Huỷ')!)
    expect(puts[0].signal.aborted).toBe(true)
    expect(pictures.revoked).toHaveLength(1)
    expect(c.scroll().querySelector('video')).toBeNull()
  })

  it('sends again as one message, and waits for the processing', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 0 })
    await sendVideo()
    await c.click(button('Gửi lại')!)
    await h.settle()

    expect(puts).toHaveLength(1)
    expect(service.send.mock.calls[1][1]).toBe(service.send.mock.calls[0][1])
    expect(server.get('c1').messages).toHaveLength(2)
    expect(c.scroll().textContent).toContain('Đang xử lý video')
    // Ảnh đầu của file trên máy còn đứng đó.
    expect(c.scroll().querySelector('video')!.getAttribute('src')).toMatch(/^blob:phim#/)
  })

  it('releases the local file once the poster is loaded', async () => {
    await open()
    await sendVideo()
    server.process('c1', 2, 1)
    await changed(2)
    expect(pictures.revoked).toHaveLength(0)

    await act(async () => void fireEvent.load(c.scroll().querySelector('img[src*="poster"]')!))
    expect(pictures.revoked).toHaveLength(1)
    expect(c.scroll().querySelector('video')).toBeNull()
  })

  it.each([
    ['today', new Date(2026, 11, 24, 14, 30), '14:30.'],
    ['another day', new Date(2026, 11, 25, 9, 5), '09:05 25/12/2026.'],
  ])('says when the next video can be sent, %s', async (_, at, when) => {
    vi.setSystemTime(new Date(2026, 11, 24, 10, 0))
    await open()
    service.requestUploads.mockRejectedValue({
      status: 429,
      code: 'VIDEO_LIMIT',
      retryAt: at.toISOString(),
    })
    await sendVideo()

    expect(c.scroll().textContent).toContain(
      `Bạn đã gửi 20 video trong 24 giờ. Gửi tiếp được lúc ${when}`,
    )
    expect(puts).toHaveLength(0)
    expect(service.send).not.toHaveBeenCalled()
    expect(button('Huỷ')).not.toBeNull()
    expect(button('Gửi lại')).not.toBeNull()
  })
})

describe('trong danh sách tin', () => {
  it('waits, then shows the poster and the duration by itself, loading nothing of the video', async () => {
    await open()
    const { seq } = server.writeVideo('c1')
    await app.signal('c1', seq)
    await h.settle()
    expect(c.line(seq).textContent).toContain('Đang xử lý video')
    expect(playButtons()).toHaveLength(0)

    server.process('c1', seq, 1)
    await changed(seq)

    expect(playButtons().map((it) => it.getAttribute('aria-label'))).toEqual([
      'Phát video, 1 phút 5 giây',
    ])
    expect(c.line(seq).textContent).toContain('1:05')
    expect(c.line(seq).textContent).not.toContain('Đang xử lý video')
    expect(c.line(seq).querySelector('img[src*="poster.jpg"]')).not.toBeNull()
    expect(c.line(seq).querySelector('video')).toBeNull()
    expect(document.querySelector('[src*="720.mp4"]')).toBeNull()
  })

  it.each([
    ['INVALID_FILE' as const, 'Không đọc được video này'],
    ['TOO_LONG' as const, 'Video dài hơn 3 phút'],
    ['PROCESSING_FAILED' as const, 'Chưa xử lý được video'],
  ])('says why a video failed: %s', async (error, words) => {
    await open()
    const { seq } = server.writeVideo('c1')
    server.process('c1', seq, 1, error)
    await app.signal('c1', seq)
    await h.settle()

    expect(c.line(seq).textContent).toContain(words)
    expect(playButtons()).toHaveLength(0)
  })

  it('plays in the same place inside the click, with controls, and takes the focus', async () => {
    const seq = await ready()

    await c.click(playButtons()[0])

    const [video] = players()
    expect(c.line(seq).contains(video)).toBe(true)
    expect(video.getAttribute('src')).toBe(SRC(seq, 1))
    expect(video.controls).toBe(true)
    expect(video.muted).toBe(false)
    expect(video.hasAttribute('playsinline')).toBe(true)
    expect(videos.play).toHaveBeenCalledTimes(1)
    expect(document.activeElement).toBe(video)
    expect(playButtons()).toHaveLength(0)
  })

  it('keeps the controls and says nothing when play is refused', async () => {
    const seq = await ready()
    videos.play.mockRejectedValue(new Error('NotAllowedError'))

    await c.click(playButtons()[0])
    await h.settle()

    expect(players()[0].controls).toBe(true)
    expect(c.line(seq).textContent).not.toContain('Chưa phát được video')
  })

  it('stops the other video when one starts', async () => {
    const first = await ready()
    const { seq } = server.writeVideo('c1')
    server.process('c1', seq, 1)
    await app.signal('c1', seq)
    await h.settle()
    await c.click(playButtons()[0])
    await c.click(playButtons()[0])
    const [a, b] = players()
    videos.pause.mockClear()

    await fire(b, 'play')

    expect(videos.pause.mock.contexts).toEqual([a])
    expect(first).not.toBe(seq)
  })

  it('leaves the arrow keys to the video, and has one tab stop per message', async () => {
    const seq = await ready()
    await c.click(playButtons()[0])
    const [video] = players()
    expect(video.tabIndex).toBe(0)

    await c.press(video, 'ArrowUp')
    expect(document.activeElement).toBe(video)

    await c.focus(c.bubbleAt(seq))
    await c.press(c.bubbleAt(seq), 'ArrowUp')
    expect(document.activeElement).toBe(c.bubbleAt(seq - 1))
    expect(video.tabIndex).toBe(-1)
  })

  it('takes the player away when the message is recalled', async () => {
    const seq = await ready()
    await watch()

    server.recall('c1', seq)
    await changed(seq)

    expect(players()).toHaveLength(0)
    expect(c.line(seq).textContent).not.toContain('1:05')
  })
})

describe('link hết hạn khi đang xem', () => {
  it.each([
    ['paused', true],
    ['playing', false],
  ])('goes on at the same second, %s as before', async (_, paused) => {
    const seq = await ready()
    const video = await watch(42)
    if (paused) await fire(video, 'pause')
    server.newLinks()
    videos.play.mockClear()

    await fire(video, 'error')

    expect(service.getMessage).toHaveBeenCalledWith('c1', seq)
    expect(video.getAttribute('src')).toBe(SRC(seq, 2))
    expect(videos.load).toHaveBeenCalled()
    // Trình duyệt đặt lại chỗ khi đổi nguồn.
    video.currentTime = 0
    await fire(video, 'timeupdate')
    await fire(video, 'loadedmetadata')
    expect(video.currentTime).toBe(42)
    expect(videos.play).toHaveBeenCalledTimes(paused ? 0 : 1)
    expect(players()[0]).toBe(video)
  })

  it('does not touch a video that plays well when a new link arrives', async () => {
    const seq = await ready()
    const video = await watch(10)

    server.newLinks()
    await changed(seq)

    expect(video.getAttribute('src')).toBe(SRC(seq, 1))
    expect(videos.load).not.toHaveBeenCalled()
  })

  it('tries once, then offers to try again', async () => {
    const seq = await ready()
    const video = await watch(30)
    server.newLinks()

    await fire(video, 'error')
    await fire(video, 'error')

    expect(service.getMessage).toHaveBeenCalledTimes(1)
    expect(c.line(seq).textContent).toContain('Chưa phát được video')

    server.newLinks()
    await c.click(button('Thử lại')!)
    await h.settle()
    expect(video.getAttribute('src')).toBe(SRC(seq, 3))
    expect(document.activeElement).toBe(video)
    await fire(video, 'loadedmetadata')
    expect(video.currentTime).toBe(30)
    expect(c.line(seq).textContent).not.toContain('Chưa phát được video')
  })

  it('asks once more for a later failure, after it played again', async () => {
    await ready()
    const video = await watch(5)
    await fire(video, 'error')
    await fire(video, 'loadedmetadata')
    await fire(video, 'canplay')

    await fire(video, 'error')

    expect(service.getMessage).toHaveBeenCalledTimes(2)
    expect(button('Thử lại')).toBeNull()
  })

  it('says it cannot play when the message cannot be fetched', async () => {
    const seq = await ready()
    const video = await watch()
    service.getMessage.mockRejectedValue({ status: 0 })

    await fire(video, 'error')

    expect(c.line(seq).textContent).toContain('Chưa phát được video')
  })
})

describe('cột Ảnh và video đã gửi', () => {
  const column = () => screen.getByRole('region', { name: 'Ảnh và video đã gửi' })
  const viewer = () => screen.queryByRole('dialog')

  async function sent() {
    server.add('c1')
    const picture = server.writePictures('c1', 1)
    server.process('c1', picture.seq, 1)
    const video = server.writeVideo('c1')
    server.process('c1', video.seq, 1)
    await h.start('/messages/c1')
    return video.seq
  }

  it('shows a video with its poster and duration, and plays it in the viewer', async () => {
    const seq = await sent()
    const tile = within(column()).getByRole('button', {
      name: 'Xem video 1 trên 2, 1 phút 5 giây',
    })
    expect(column().textContent).toContain('1:05')
    expect(column().querySelector('video')).toBeNull()

    await c.click(tile)
    await h.settle()
    expect(viewer()!.getAttribute('aria-label')).toBe('Xem video')
    expect(viewer()!.querySelector('video')).toBeNull()
    await c.click(within(viewer()!).getByRole('button', { name: 'Phát video, 1 phút 5 giây' }))
    const video = viewer()!.querySelector('video')!
    expect(video.getAttribute('src')).toBe(SRC(seq, 1))
    expect(document.activeElement).toBe(video)

    // Phím mũi tên thuộc về video khi nó giữ tiêu điểm.
    await c.press(video, 'ArrowRight')
    expect(viewer()!.querySelector('video')).toBe(video)
    await c.press(within(viewer()!).getByRole('button', { name: 'Đóng' }), 'ArrowRight')
    expect(viewer()!.getAttribute('aria-label')).toBe('Xem ảnh')
    expect(viewer()!.querySelector('video')).toBeNull()
  })
})

describe('chữ thay cho video', () => {
  it('says "Video" in the list, the notice, the quote and the reply bar', async () => {
    server.add('c2', 'chi', 1)
    await open()
    const { seq } = server.writeVideo('c1')
    await app.signal('c1', seq)
    await h.settle()

    expect(h.row('Bình').textContent).toContain('Đã gửi một video')
    expect(document.body.textContent).toContain('Tin mới từ Bình Trần: Đã gửi một video')

    await c.choose(seq, 'Trả lời')
    expect(screen.getByRole('group', { name: /^Đang trả lời/ }).textContent).toContain('Video')
    await c.write('hay')
    expect(c.quote(seq + 1)!.textContent).toBe('Video')

    const other = server.writeVideo('c2')
    await app.signal('c2', other.seq)
    await h.settle()
    expect(h.notice()!.textContent).toContain('Đã gửi một video')
  })
})
