import { act, cleanup, fireEvent, screen, within } from '@testing-library/react'
import axios from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as c from '@/pages/Messages/chatHelpers'
import * as h from '@/pages/Messages/testHarness'
import { messageService } from '@/services/messageService'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import type { ChatMessage, MessagePage } from '@/types/api'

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

/** Các lần PUT thẳng tới kho ảnh, giả ở chính lời gọi axios. */
interface Put {
  url: string
  file: File
  config: {
    headers: Record<string, string>
    signal: AbortSignal
    onUploadProgress: (event: { loaded: number }) => void
  }
  done: () => void
  fail: () => void
}
let puts: Put[]
/** Tên file sẽ hỏng ngay khi tải. */
let broken: Set<string>
/** `true`: PUT xong ngay. */
let instant: boolean

beforeEach(() => {
  vi.useFakeTimers()
  vi.resetAllMocks()
  puts = []
  broken = new Set()
  instant = true
  vi.spyOn(axios, 'put').mockImplementation(((url: string, file: File, config: Put['config']) => {
    const waiting = c.deferred<object>()
    const put = {
      url,
      file,
      config,
      done: () => waiting.resolve({}),
      fail: () => waiting.reject(new Error('mất mạng')),
    }
    puts.push(put)
    config.signal.addEventListener('abort', put.fail)
    if (broken.has(file.name)) put.fail()
    else if (instant) put.done()
    return waiting.promise
  }) as never)
  pictures = h.fakePictures()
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

const jpg = (name: string, options = {}) => pictures.file(name, options)
const several = (count: number) => Array.from({ length: count }, (_, i) => jpg(`p${i + 1}`))
const input = () => document.querySelector<HTMLInputElement>('input[type="file"]')!
const pick = async (...files: File[]) => {
  await act(async () => void fireEvent.change(input(), { target: { files } }))
  await h.settle()
}
const tray = () => screen.queryByRole('group', { name: 'Ảnh sắp gửi' })
const trayShows = () =>
  [...(tray()?.querySelectorAll('img') ?? [])].map((it) => it.getAttribute('src')!.split('#')[0])
const send = () => c.click(screen.getByRole('button', { name: 'Gửi' }))
const sendPictures = async (files: File[], text = '') => {
  await pick(...files)
  if (text) fireEvent.change(c.composer(), { target: { value: text } })
  await send()
  await h.settle()
}
const progress = () => screen.queryByRole('progressbar', { name: 'Tải ảnh lên' })
const button = (name: string | RegExp) => screen.queryByRole('button', { name })
const lastId = () => service.send.mock.calls.at(-1)![4]
const images = (element: Element) =>
  [...element.querySelectorAll('img[data-picture]')].map((it) => it.getAttribute('src')!)
const changed = async (seq: number, id = 'c1') => {
  await app.emit('chat.changed', { conversationId: id, seq })
  await h.settle()
}
const load = async (element: Element) => {
  await act(async () => element.querySelectorAll('img').forEach((it) => void fireEvent.load(it)))
}
const breakImage = async (image: Element) => {
  await act(async () => void fireEvent.error(image))
  await h.settle()
}
const column = () => screen.getByRole('region', { name: 'Ảnh và video đã gửi' })
const viewer = () => screen.queryByRole('dialog', { name: 'Xem ảnh' })
const shown = () => viewer()!.querySelector('img[data-picture]')?.getAttribute('src')

describe('1. chọn ảnh', () => {
  it('has a picture button that takes JPEG, PNG and WebP, several at once', async () => {
    await open()

    expect(button('Thêm ảnh hoặc video')).not.toBeNull()
    expect(input().accept).toBe(
      'image/jpeg,image/png,image/webp,video/mp4,video/quicktime,video/webm',
    )
    expect(input().multiple).toBe(true)
  })

  it('shows them in a tray in sending order, each can be taken out', async () => {
    await open()

    await pick(...several(3))
    expect(trayShows()).toEqual(['blob:p1', 'blob:p2', 'blob:p3'])

    await c.click(button('Bỏ ảnh 2')!)
    expect(trayShows()).toEqual(['blob:p1', 'blob:p3'])
    expect(pictures.revoked).toEqual([expect.stringMatching(/^blob:p2#/)])
    expect(document.activeElement).toBe(button('Bỏ ảnh 2'))
  })

  it('keeps the first 10 and says so', async () => {
    await open()

    await pick(...several(8))
    await pick(...[9, 10, 11, 12].map((i) => jpg(`p${i}`)))

    expect(trayShows()).toHaveLength(10)
    expect(trayShows().at(-1)).toBe('blob:p10')
    expect(tray()!.textContent).toContain('Mỗi tin tối đa 10 ảnh')
  })

  it('takes files dropped on the chat, and says where only while files are dragged', async () => {
    await open()
    const chat = c.scroll()

    fireEvent.dragEnter(chat, { dataTransfer: { types: ['text/plain'] } })
    fireEvent.dragOver(chat, { dataTransfer: { types: ['text/plain'] } })
    expect(screen.queryByText('Thả ảnh hoặc video vào đây')).toBeNull()

    await act(async () => void fireEvent.dragOver(chat, { dataTransfer: { types: ['Files'] } }))
    expect(screen.queryByText('Thả ảnh hoặc video vào đây')).not.toBeNull()

    await act(
      async () =>
        void fireEvent.drop(chat, { dataTransfer: { types: ['Files'], files: several(2) } }),
    )
    await h.settle()
    expect(screen.queryByText('Thả ảnh hoặc video vào đây')).toBeNull()
    expect(trayShows()).toEqual(['blob:p1', 'blob:p2'])
  })

  it('takes pasted pictures and leaves pasted text to the text box', async () => {
    await open()
    const paste = (files: File[], text: string) =>
      fireEvent.paste(c.composer(), { clipboardData: { files, getData: () => text } })

    // `true`: trình duyệt vẫn làm việc dán chữ của nó.
    expect(paste([], 'chào')).toBe(true)
    expect(paste([jpg('anh-kem')], 'ô bảng tính')).toBe(true)
    expect(tray()).toBeNull()

    expect(paste([jpg('p1')], '')).toBe(false)
    await h.settle()
    expect(trayShows()).toEqual(['blob:p1'])
  })

  it('keeps the tray when the composer is locked and unlocked', async () => {
    await open()
    await pick(...several(2))

    service.getConversation.mockImplementation(async (id) => ({
      ...server.conversation(id),
      canSend: false,
    }))
    await app.emit('chat.conversation', { conversationId: 'c1' })
    await h.settle()
    expect(button('Thêm ảnh hoặc video')).toBeNull()

    service.getConversation.mockImplementation(async (id) => server.conversation(id))
    await app.emit('chat.conversation', { conversationId: 'c1' })
    await h.settle()
    expect(trayShows()).toEqual(['blob:p1', 'blob:p2'])
  })
})

describe('2. kiểm trước khi tải', () => {
  it('refuses each bad file with its reason, the others stay and nothing is uploaded', async () => {
    await open()

    await pick(
      jpg('tot'),
      jpg('phim', { type: 'image/gif' }),
      jpg('nang', { size: 10 * 1024 * 1024 + 1 }),
      jpg('to', { width: 10000, height: 6000 }),
      jpg('pdf', { broken: true }),
      jpg('tot2'),
    )

    expect(trayShows()).toEqual(['blob:tot', 'blob:tot2'])
    const lines = within(tray()!)
      .getAllByRole('listitem')
      .map((it) => it.textContent)
      .join('|')
    expect(lines).toContain('phim: Chỉ nhận ảnh JPG, PNG hoặc WebP')
    expect(lines).toContain('nang: Quá 10 MB')
    expect(lines).toContain('to: Quá 52 triệu điểm ảnh')
    expect(lines).toContain('pdf: Không đọc được ảnh này')
    expect(service.requestUploads).not.toHaveBeenCalled()
    expect(puts).toHaveLength(0)
  })
})

describe('3. gửi', () => {
  it('stands at once with the local pictures and one progress for all files', async () => {
    instant = false
    await open()
    await sendPictures([jpg('p1', { size: 100 }), jpg('p2', { size: 300 })])

    expect(tray()).toBeNull()
    expect(images(c.scroll())).toEqual([
      expect.stringMatching(/^blob:p1#/),
      expect.stringMatching(/^blob:p2#/),
    ])
    await act(async () => puts[1].config.onUploadProgress({ loaded: 180 }))
    expect(progress()!.getAttribute('aria-valuenow')).toBe('45')
    expect(c.scroll().textContent).toContain('Đang tải ảnh lên… 45%')
    expect(button('Huỷ')).not.toBeNull()
    expect(service.send).not.toHaveBeenCalled()
  })

  it('sends on Enter, without text, the ids in the order chosen whatever is up first', async () => {
    instant = false
    await open()
    await pick(...several(3))
    fireEvent.keyDown(c.composer(), { key: 'Enter' })
    await h.settle()

    for (const put of puts.toReversed()) await act(async () => put.done())
    await h.settle()

    expect(service.send.mock.calls[0][2]).toBe('')
    expect(lastId()).toEqual(['up-1', 'up-2', 'up-3'])
    expect(progress()).toBeNull()
  })

  it('sends only blanks as no text, and counts the text as for a text message', async () => {
    await open()
    await pick(jpg('p1'))
    fireEvent.change(c.composer(), { target: { value: 'a'.repeat(2001) } })
    await send()
    expect(service.requestUploads).not.toHaveBeenCalled()

    fireEvent.change(c.composer(), { target: { value: '   ' } })
    await send()
    await h.settle()
    expect(service.send.mock.calls[0][2]).toBe('')
  })

  it('puts straight to the picture store: only Content-Type, never the token', async () => {
    await open()
    await sendPictures([jpg('p1', { type: 'image/webp' })])

    expect(puts[0].url).toBe('http://rustfs.test/put/up-1')
    expect(puts[0].config.headers).toEqual({ 'Content-Type': 'image/webp' })
  })

  it('does not hold back a text written after the pictures, or a second lot', async () => {
    instant = false
    await open()
    await sendPictures([jpg('p1')])

    await c.write('chữ sau ảnh')
    expect(service.send.mock.calls.map((it) => it[2])).toEqual(['chữ sau ảnh'])

    await sendPictures([jpg('p2')], 'đợt hai')
    await act(async () => puts[1].done())
    await h.settle()
    expect(service.send.mock.calls.map((it) => it[2])).toEqual(['chữ sau ảnh', 'đợt hai'])
  })
})

describe('4. Huỷ', () => {
  it('stops the uploads and removes the message: nothing is stored', async () => {
    instant = false
    await open()
    await sendPictures(several(2), 'bỏ đi')

    await c.click(button('Huỷ')!)
    await h.settle()

    expect(puts.every((it) => it.config.signal.aborted)).toBe(true)
    expect(service.send).not.toHaveBeenCalled()
    expect(h.texts()).toEqual(['chào'])
    expect(progress()).toBeNull()
    expect(pictures.revoked).toHaveLength(2)
    expect(document.activeElement).toBe(c.composer())
  })

  it('is gone once the message itself is being posted', async () => {
    const posting = c.deferred<ChatMessage>()
    await open()
    service.send.mockReturnValue(posting.promise)
    await sendPictures([jpg('p1')])

    expect(service.send).toHaveBeenCalled()
    expect(button('Huỷ')).toBeNull()
    expect(c.scroll().textContent).toContain('Đang gửi…')
  })
})

describe('5. khi hỏng', () => {
  it('offers to send again, without uploading again what is already up, same id', async () => {
    broken.add('p2')
    await open()
    await sendPictures(several(3), 'ba ảnh')

    expect(c.scroll().textContent).toContain('Chưa gửi được.')
    expect(button('Huỷ')).not.toBeNull()
    expect(service.send).not.toHaveBeenCalled()

    broken.clear()
    await c.click(button('Gửi lại')!)
    await h.settle()

    expect(puts.map((it) => it.file.name)).toEqual(['p1', 'p2', 'p3', 'p2'])
    expect(lastId()).toEqual(['up-1', 'up-4', 'up-3'])
    expect(c.scroll().textContent).not.toContain('Chưa gửi được.')
  })

  it('uses the same id when the answer was lost, so one message at most', async () => {
    await open()
    const stored = service.send.getMockImplementation()!
    service.send.mockImplementationOnce(async (...args) => {
      await stored(...args)
      throw { status: 0 }
    })
    await sendPictures([jpg('p1')])
    await c.click(button('Gửi lại')!)
    await h.settle()

    const [first, second] = service.send.mock.calls
    expect(second[1]).toBe(first[1])
    expect(puts).toHaveLength(1)
    expect(server.get('c1').messages).toHaveLength(2)
  })

  const missing = (ids: string[]) => ({ status: 409, code: 'UPLOAD_MISSING', attachmentIds: ids })

  it('uploads the files the server misses again once, by itself', async () => {
    await open()
    service.send.mockRejectedValueOnce(missing(['up-2']))
    await sendPictures(several(3))

    expect(puts.map((it) => it.file.name)).toEqual(['p1', 'p2', 'p3', 'p2'])
    expect(lastId()).toEqual(['up-1', 'up-4', 'up-3'])
    expect(service.send).toHaveBeenCalledTimes(2)
    expect(service.send.mock.calls[1][1]).toBe(service.send.mock.calls[0][1])
  })

  it('counts as failed when they are still missing', async () => {
    await open()
    service.send.mockImplementation(async (...args) => {
      throw missing([args[4]![0]])
    })
    await sendPictures([jpg('p1')])

    expect(service.send).toHaveBeenCalledTimes(2)
    expect(c.scroll().textContent).toContain('Chưa gửi được.')
  })

  it('starts over after the server refused the ids', async () => {
    await open()
    service.send.mockRejectedValueOnce({ status: 400, field: 'attachmentIds' })
    await sendPictures(several(2))
    expect(puts).toHaveLength(2)

    await c.click(button('Gửi lại')!)
    await h.settle()

    expect(puts).toHaveLength(4)
    expect(lastId()).toEqual(['up-3', 'up-4'])
  })

  it('locks the composer when the request for links says not messageable', async () => {
    await open()
    service.requestUploads.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
    service.getConversation.mockImplementation(async (id) => ({
      ...server.conversation(id),
      canSend: false,
    }))
    await sendPictures([jpg('p1')])

    expect(button('Thêm ảnh hoặc video')).toBeNull()
    expect(puts).toHaveLength(0)
  })

  it('says when it can be sent again after too many', async () => {
    await open()
    service.send.mockRejectedValue({ status: 429, retryAt: '2026-12-24T03:05:00Z' })
    await sendPictures([jpg('p1')])

    expect(c.scroll().textContent).toContain('Bạn gửi quá nhanh')
    expect(button('Huỷ')).not.toBeNull()
  })

  it('is gone when the conversation no longer exists for this person', async () => {
    await open()
    service.requestUploads.mockRejectedValue({ status: 404 })
    await sendPictures([jpg('p1')])

    expect(screen.queryByText('Không có cuộc trò chuyện này')).not.toBeNull()
  })
})

describe('giữa chừng', () => {
  it('goes on while the person is in another conversation, and is there on return', async () => {
    instant = false
    server.add('c2', 'chi', 1)
    await open()
    await sendPictures([jpg('p1')])

    await h.navigateTo('/messages/c2')
    await h.settle()
    await h.navigateTo('/messages/c1')
    await h.settle()
    expect(progress()).not.toBeNull()

    await act(async () => puts[0].done())
    await h.settle()
    expect(service.send).toHaveBeenCalledTimes(1)
    expect(server.get('c1').messages.at(-1)!.attachments).toHaveLength(1)
  })

  it('aborts the uploads and sends nothing after signing out', async () => {
    instant = false
    const view = await open()
    await sendPictures([jpg('p1')])

    view.rerender(h.app('/messages/c1', null))
    await h.settle()

    expect(puts[0].config.signal.aborted).toBe(true)
    expect(service.send).not.toHaveBeenCalled()
    expect(pictures.revoked).toHaveLength(1)
  })

  it('revokes the pictures still in the tray when the conversation is left', async () => {
    server.add('c2', 'chi', 1)
    await open()
    await pick(...several(2))

    await h.navigateTo('/messages/c2')

    expect(pictures.revoked).toHaveLength(2)
  })
})

describe('6. trong danh sách tin', () => {
  it('shows a quiet frame while processing, then the pictures in the order of the sender', async () => {
    await open()
    server.writePictures('c1', 3)
    await app.signal('c1', 2)
    await h.settle()
    expect(within(c.line(2)).getAllByText('Ảnh đang được xử lý')).toHaveLength(3)

    server.process('c1', 2, 3)
    await changed(2)
    server.process('c1', 2, 1)
    server.process('c1', 2, 2)
    await changed(2)

    expect(images(c.line(2))).toEqual(
      [1, 2, 3].map((i) => `http://cdn.test/voyager-chat/c1-2-${i}/480.jpg?e=1`),
    )
    expect(within(c.line(2)).queryByText('Ảnh đang được xử lý')).toBeNull()
  })

  it('keeps one picture in its proportions, lays several out as squares', async () => {
    await open()
    server.writePictures('c1', 1)
    server.process('c1', 2, 1)
    server.writePictures('c1', 2)
    server.writePictures('c1', 5)
    await app.signal('c1', 4)
    await h.settle()

    const box = (seq: number) => c.line(seq).querySelector<HTMLElement>('[data-pictures]')!
    expect(box(2).dataset.pictures).toBe('1')
    expect(box(2).querySelector<HTMLElement>('[data-frame]')!.style.aspectRatio).toBe('2048 / 1536')
    expect(box(3).className).toContain('grid-cols-2')
    expect(box(4).className).toContain('grid-cols-3')
    const image = box(2).querySelector('img')!
    expect([image.getAttribute('loading'), image.width, image.height]).toEqual(['lazy', 2048, 1536])
  })

  it('says why a picture failed', async () => {
    await open()
    server.writePictures('c1', 3)
    server.process('c1', 2, 1, 'INVALID_FILE')
    server.process('c1', 2, 2, 'TOO_MANY_PIXELS')
    server.process('c1', 2, 3, 'PROCESSING_FAILED')
    await app.signal('c1', 2)
    await h.settle()

    const text = c.line(2).textContent
    expect(text).toContain('Không đọc được ảnh này')
    expect(text).toContain('Ảnh có quá nhiều điểm ảnh')
    expect(text).toContain('Chưa xử lý được ảnh')
  })

  it('puts the text in a bubble under the pictures, and no empty bubble without text', async () => {
    await open()
    server.writePictures('c1', 1, 'kèm chữ')
    server.writePictures('c1', 2)
    await app.signal('c1', 3)
    await h.settle()

    expect(c.bubbleAt(2).textContent).toBe('kèm chữ')
    expect(c.bubbleAt(3).textContent).toBe('2 ảnh')
    expect(c.bubbleAt(3).firstElementChild!.className).toContain('sr-only')
    expect(c.bubbleAt(3).className).not.toMatch(/bg-canvas|bg-primary/)
  })

  it('keeps the local picture until the one from the CDN has loaded, then revokes it', async () => {
    await open()
    await sendPictures([jpg('p1')])
    expect(images(c.line(2))).toEqual([expect.stringMatching(/^blob:p1#/)])

    server.process('c1', 2, 1)
    await changed(2)
    expect(images(c.line(2))).toEqual([expect.stringMatching(/^blob:p1#/)])
    expect(pictures.revoked).toEqual([])

    await load(c.line(2))
    expect(images(c.line(2))).toEqual(['http://cdn.test/voyager-chat/up-1/480.jpg?e=1'])
    expect(pictures.revoked).toEqual([expect.stringMatching(/^blob:p1#/)])
  })

  it('does not go back to processing when the result came before the answer of the send', async () => {
    const answer = c.deferred<ChatMessage>()
    await open()
    let stored!: ChatMessage
    const real = service.send.getMockImplementation()!
    service.send.mockImplementation(async (...args) => {
      stored = await real(...args)
      return answer.promise
    })
    await sendPictures([jpg('p1')])
    await app.signal('c1', 2)
    await h.settle()
    server.process('c1', 2, 1)
    await changed(2)

    await act(async () => answer.resolve(stored))
    await h.settle()

    expect(within(c.line(2)).queryByRole('button', { name: 'Xem ảnh' })).not.toBeNull()
    expect(c.scroll().querySelectorAll('[data-row]')).toHaveLength(2)
  })

  it('shows a picture that became ready while the connection was down', async () => {
    await open()
    server.writePictures('c1', 1)
    await app.signal('c1', 2)
    await h.settle()

    server.process('c1', 2, 1)
    await app.socketOpen()
    await h.settle()

    expect(images(c.line(2))).toEqual(['http://cdn.test/voyager-chat/c1-2-1/480.jpg?e=1'])
  })
})

describe('link', () => {
  async function ready(count = 2) {
    await open()
    server.writePictures('c1', count)
    for (let i = 1; i <= count; i++) server.process('c1', 2, i)
    await app.signal('c1', 2)
    await h.settle()
  }

  it('does not load a loaded picture again because its link is new', async () => {
    await ready(1)
    await load(c.line(2))

    server.newLinks()
    await changed(2)

    expect(images(c.line(2))).toEqual(['http://cdn.test/voyager-chat/c1-2-1/480.jpg?e=1'])
  })

  it('takes the new link of a picture that has not loaded', async () => {
    await ready(1)

    server.newLinks()
    await changed(2)

    expect(images(c.line(2))).toEqual(['http://cdn.test/voyager-chat/c1-2-1/480.jpg?e=2'])
  })

  it('asks for the message once for all its pictures, then says it could not load', async () => {
    await ready(2)
    const asked = c.deferred<void>()
    const real = service.getMessage.getMockImplementation()!
    service.getMessage.mockClear()
    service.getMessage.mockImplementation(async (...args) => {
      await asked.promise
      return real(...args)
    })
    server.newLinks()

    for (const image of c.line(2).querySelectorAll('img')) await breakImage(image)
    expect(service.getMessage).toHaveBeenCalledTimes(1)
    await act(async () => asked.resolve())
    await h.settle()
    expect(images(c.line(2))).toEqual(
      [1, 2].map((i) => `http://cdn.test/voyager-chat/c1-2-${i}/480.jpg?e=2`),
    )

    await breakImage(c.line(2).querySelector('img')!)
    expect(c.line(2).textContent).toContain('Chưa tải được ảnh')

    server.newLinks()
    await c.click(within(c.line(2)).getByRole('button', { name: 'Thử lại' }))
    await h.settle()
    expect(images(c.line(2))[0]).toBe('http://cdn.test/voyager-chat/c1-2-1/480.jpg?e=3')
    expect(document.activeElement).not.toBe(document.body)
  })

  it('tries the same link again when the new one is no different', async () => {
    await ready(1)
    const before = c.line(2).querySelector('img')

    await breakImage(before!)

    const after = c.line(2).querySelector('img')!
    expect(after).not.toBe(before)
    expect(after.getAttribute('src')).toBe(before!.getAttribute('src'))
  })
})

describe('7. xem lớn', () => {
  async function five() {
    await open()
    server.writePictures('c1', 5)
    for (let i = 1; i <= 5; i++) server.process('c1', 2, i)
    await app.signal('c1', 2)
    await h.settle()
    const opener = within(c.line(2)).getByRole('button', { name: 'Xem ảnh 2 trên 5' })
    await c.focus(opener)
    await c.click(opener)
    await h.settle()
    return opener
  }

  it('shows the large pictures of that message, with place, sender and time', async () => {
    await five()

    expect(shown()).toBe('http://cdn.test/voyager-chat/c1-2-2/2048.jpg?e=1')
    expect(viewer()!.textContent).toContain('2 trên 5')
    expect(viewer()!.textContent).toContain('Bình Trần')
    expect(viewer()!.querySelector('time')!.getAttribute('datetime')).toBe(
      server.message('c1', 2).sentAt,
    )
  })

  it('moves with the buttons and the arrow keys, not past the ends', async () => {
    await five()
    const box = viewer()!

    await c.press(box, 'ArrowRight')
    expect(box.textContent).toContain('3 trên 5')
    await c.click(within(box).getByRole('button', { name: 'Ảnh trước' }))
    await c.press(box, 'ArrowLeft')
    await c.press(box, 'ArrowLeft')
    expect(box.textContent).toContain('1 trên 5')
    for (let i = 0; i < 6; i++) {
      await c.click(within(box).getByRole('button', { name: 'Ảnh sau' }))
    }
    expect(box.textContent).toContain('5 trên 5')
  })

  it('closes on Esc and on Đóng, the focus back on the picture it came from', async () => {
    const opener = await five()

    await act(async () => void fireEvent(viewer()!, new Event('cancel', { cancelable: true })))
    expect(viewer()).toBeNull()
    expect(document.activeElement).toBe(opener)

    await c.click(opener)
    await c.click(within(viewer()!).getByRole('button', { name: 'Đóng' }))
    expect(viewer()).toBeNull()
    expect(document.activeElement).toBe(opener)
  })

  it('closes when the message is recalled meanwhile', async () => {
    await five()

    server.recall('c1', 2)
    await changed(2)

    expect(viewer()).toBeNull()
    expect(document.activeElement).toBe(c.bubbleAt(2))
  })

  it('closes when the recall is only learned from the quote of a newer message', async () => {
    await five()

    server.recall('c1', 2)
    server.write('c1', 'ơ', undefined, 2)
    await app.signal('c1', 3)
    await h.settle()

    expect(viewer()).toBeNull()
  })
})

describe('8. cột Ảnh và video đã gửi', () => {
  async function withPictures(counts: number[]) {
    server.add('c1')
    for (const count of counts) {
      const { seq } = server.writePictures('c1', count)
      for (let i = 1; i <= count; i++) server.process('c1', seq, i)
    }
    await h.start('/messages/c1')
    await h.settle()
  }
  const ids = () => images(column()).map((it) => it.split('/')[4])

  it('says so when there is no picture', async () => {
    await open()

    expect(column().textContent).toContain('Chưa có ảnh hay video nào trong cuộc trò chuyện này.')
  })

  it('offers to try again when loading failed', async () => {
    service.getAttachments.mockRejectedValueOnce({ status: 0 })
    await withPictures([2])
    expect(ids()).toEqual([])

    await c.click(within(column()).getByRole('button', { name: 'Thử lại' }))
    await h.settle()

    expect(ids()).toEqual(['c1-1-2', 'c1-1-1'])
  })

  it('lists them newest first and takes the next page near its end', async () => {
    await withPictures([10, 10, 10, 2])

    expect(ids()).toHaveLength(32)
    expect(ids().slice(0, 3)).toEqual(['c1-4-2', 'c1-4-1', 'c1-3-10'])
    expect(new Set(ids()).size).toBe(32)
    expect(service.getAttachments.mock.calls.map((it) => it[1])).toEqual([undefined, '30'])
  })

  it('follows the messages: adds what became ready, takes away what was recalled', async () => {
    await withPictures([1])
    server.writePictures('c1', 2)
    await app.signal('c1', 2)
    await h.settle()
    service.getAttachments.mockClear()

    server.process('c1', 2, 2)
    await changed(2)
    expect(ids()).toEqual(['c1-2-2', 'c1-1-1'])
    server.process('c1', 2, 1)
    await changed(2)
    expect(ids()).toEqual(['c1-2-2', 'c1-2-1', 'c1-1-1'])

    server.recall('c1', 2)
    await changed(2)
    expect(ids()).toEqual(['c1-1-1'])
    expect(service.getAttachments).not.toHaveBeenCalled()
  })

  it('loses at once the picture of a message recalled in this tab, without any signal', async () => {
    server.add('c1')
    server.writePictures('c1', 1, '', 'me')
    server.process('c1', 1, 1)
    await h.start('/messages/c1')
    await h.settle()
    expect(ids()).toEqual(['c1-1-1'])

    await c.choose(1, 'Thu hồi')
    await c.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Thu hồi' }))
    await h.settle()

    expect(ids()).toEqual([])
  })

  it('takes away a recalled picture of a message that is not in the loaded window', async () => {
    server.add('c1')
    server.writePictures('c1', 1)
    server.process('c1', 1, 1)
    for (let i = 0; i < 60; i++) server.write('c1')
    await h.start('/messages/c1')
    await h.settle()
    expect(ids()).toEqual(['c1-1-1'])

    server.recall('c1', 1)
    server.write('c1', 'ơ', undefined, 1)
    await app.signal('c1', 62)
    await h.settle()

    expect(ids()).toEqual([])
  })

  it('does not bring back a recalled picture with a page asked for before', async () => {
    const late = c.deferred<Awaited<ReturnType<typeof messageService.getAttachments>>>()
    service.getAttachments.mockReturnValue(late.promise)
    await withPictures([1])
    const old = server.attachments('c1')
    server.recall('c1', 1)
    await changed(1)

    await act(async () => late.resolve(old))
    await h.settle()

    expect(ids()).toEqual([])
  })

  it('asks for the loaded pages again after a reconnect, one at a time', async () => {
    await withPictures([10, 10, 10, 2])
    server.recall('c1', 1)
    service.getAttachments.mockClear()
    const first = c.deferred<void>()
    const real = service.getAttachments.getMockImplementation()!
    service.getAttachments.mockImplementationOnce(async (...args) => {
      await first.promise
      return real(...args)
    })

    await app.socketOpen()
    await h.settle()
    expect(service.getAttachments).toHaveBeenCalledTimes(1)
    await act(async () => first.resolve())
    await h.settle()

    expect(ids()).toHaveLength(22)
  })

  it('still takes the next page when a reconnect came while it was loading', async () => {
    const real = service.getAttachments.getMockImplementation()!
    service.getAttachments.mockImplementation((id, cursor) =>
      cursor ? new Promise(() => {}) : real(id, cursor),
    )
    await withPictures([10, 10, 10, 2])
    service.getAttachments.mockImplementation(real)

    await app.socketOpen()
    await h.settle()

    expect(ids()).toHaveLength(32)
    expect(column().textContent).not.toContain('Đang tải')
  })

  it('opens the large view over the pictures of the column, from there to the message', async () => {
    await withPictures([2, 1])
    const jumped = () => document.activeElement === c.bubbleAt(1)

    await c.click(within(column()).getByRole('button', { name: 'Xem ảnh 2 trên 3' }))
    await h.settle()
    expect(shown()).toContain('/c1-1-2/2048.jpg')
    expect(viewer()!.textContent).toContain('2 trên 3')
    expect(viewer()!.textContent).toContain('Bình Trần')

    await c.click(within(viewer()!).getByRole('button', { name: 'Tới tin nhắn' }))
    await h.settle()
    expect(viewer()).toBeNull()
    expect(jumped()).toBe(true)
  })

  it('on a narrow window is asked only when the column is opened, and closes with the jump', async () => {
    const show = (IntersectionObserver as unknown as { show: (f: (e: Element) => boolean) => void })
      .show
    const panel = () => document.getElementById('chat-info')
    await act(async () => show((e) => !e.closest('#chat-info.max-\\[85rem\\]\\:hidden')))
    await withPictures([1])
    expect(service.getAttachments).not.toHaveBeenCalled()

    await c.click(screen.getByRole('button', { name: 'Thông tin cuộc trò chuyện' }))
    await act(async () => show((e) => !e.closest('#chat-info.max-\\[85rem\\]\\:hidden')))
    await h.settle()
    expect(ids()).toEqual(['c1-1-1'])

    await c.click(within(column()).getByRole('button', { name: 'Xem ảnh' }))
    await c.click(within(viewer()!).getByRole('button', { name: 'Tới tin nhắn' }))
    await h.settle()
    expect(panel()!.className).toContain('max-[85rem]:hidden')
    expect(document.activeElement).toBe(c.bubbleAt(1))
  })
})

describe('9. chữ thay cho ảnh', () => {
  it('names them in the list, the notice and the spoken line', async () => {
    server.add('c2', 'chi', 1)
    await open()

    server.writePictures('c1', 3)
    await app.signal('c1', 2)
    await h.settle()
    expect(h.row('Bình Trần').textContent).toContain('Đã gửi 3 ảnh')
    expect(document.body.textContent).toContain('Tin mới từ Bình Trần: Đã gửi 3 ảnh')

    server.writePictures('c2', 1)
    await app.signal('c2', 2)
    await h.settle()
    expect(h.notice()!.textContent).toContain('Đã gửi một ảnh')

    await sendPictures([jpg('p1')])
    expect(h.row('Bình Trần').textContent).toContain('Bạn: Đã gửi một ảnh')
  })

  it('says "Ảnh" in the reply bar and the quote of a picture without text', async () => {
    await open()
    server.writePictures('c1', 1)
    server.write('c1', 'đẹp quá', 'me', 2)
    await app.signal('c1', 3)
    await h.settle()

    expect(c.quote(3)!.textContent).toBe('Ảnh')
    await c.choose(2, 'Trả lời')
    expect(screen.getByRole('group', { name: /^Đang trả lời/ }).textContent).toContain('Ảnh')
  })
})

describe('thu hồi là vĩnh viễn', () => {
  it('a late page does not bring the pictures back, in the list or the quote', async () => {
    await open()
    server.writePictures('c1', 2)
    server.process('c1', 2, 1)
    server.process('c1', 2, 2)
    server.write('c1', 'đẹp', 'me', 2)
    await app.signal('c1', 3)
    await h.settle()
    const old: MessagePage = server.page('c1')
    const late = c.deferred<MessagePage>()
    service.getMessages.mockReturnValueOnce(late.promise)
    await app.socketOpen()

    server.recall('c1', 2)
    await changed(2)
    await act(async () => late.resolve(old))
    await h.settle()

    expect(images(c.line(2))).toEqual([])
    expect(c.line(2).textContent).toContain('Tin nhắn đã được thu hồi')
    expect(c.quote(3)!.textContent).toBe('Tin nhắn đã được thu hồi')
  })

  it('revokes the local pictures of a message recalled before they were replaced', async () => {
    await open()
    await sendPictures([jpg('p1')])

    server.recall('c1', 2)
    await changed(2)

    expect(images(c.line(2))).toEqual([])
    expect(pictures.revoked).toHaveLength(1)
  })
})

describe('bàn phím', () => {
  it('keeps one tab stop per message, then its actions, its pictures and the quote', async () => {
    await open()
    server.writePictures('c1', 2, 'hai ảnh')
    server.process('c1', 2, 1)
    server.process('c1', 2, 2)
    server.write('c1', 'cuối')
    await app.signal('c1', 3)
    await h.settle()
    const pictureStops = () =>
      within(c.line(2))
        .getAllByRole('button', { name: /^Xem ảnh/ })
        .map((it) => it.tabIndex)
    expect(pictureStops()).toEqual([-1, -1])

    await c.focus(c.bubbleAt(2))

    expect(pictureStops()).toEqual([0, 0])
    const order = [...c.line(2).querySelectorAll('[data-seq], button')].map(
      (it) => it.getAttribute('aria-label') ?? 'tin',
    )
    expect(order).toEqual(['tin', 'Trả lời', 'Xem ảnh 1 trên 2', 'Xem ảnh 2 trên 2'])
  })
})
