import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { useState } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { Comments } from '@/components/post/Comments'
import { PostDialog } from '@/components/post/PostDialog'
import { comment, post } from '@/components/post/testComments'
import { testFile } from '@/components/post/testFiles'
import { AuthContext } from '@/contexts/authContext'
import { postSignals } from '@/contexts/postSignals'
import { commentService } from '@/services/commentService'
import { postService } from '@/services/postService'
import { uploadService } from '@/services/uploadService'
import type { Post, PostComment } from '@/types/post'

vi.mock('@/services/commentService', () => ({
  commentService: {
    list: vi.fn(),
    replies: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    remove: vi.fn(),
    setCommenting: vi.fn(),
  },
}))
vi.mock('@/services/postService', () => ({ postService: { requestUploads: vi.fn() } }))
vi.mock('@/services/uploadService', () => ({ uploadService: { put: vi.fn() } }))
vi.mock('@/utils/pictures', async (real) => ({
  ...(await real()),
  checkPicture: async (file: File) =>
    file.name.startsWith('huge') ? { reason: 'Quá 52 triệu điểm ảnh' } : { width: 4, height: 3 },
}))
vi.mock('@/components/post/ReactionButton', () => ({ ReactionButton: () => null }))
vi.mock('@/components/post/ReactionSummary', () => ({ ReactionSummary: () => null }))
vi.mock('@/components/post/PostCard', () => ({ PostCard: () => null }))

const service = vi.mocked(commentService)
const uploads = vi.mocked(postService.requestUploads)
const put = vi.mocked(uploadService.put)
const gone = vi.fn()
const closed = vi.fn()

const file = (name: string, type = 'image/jpeg', size = 100) => {
  const made = new File(['x'], name, { type })
  Object.defineProperty(made, 'size', { value: size })
  return made
}

function Harness({ initial }: { initial: Post }) {
  const [value, setValue] = useState(initial)
  return <Comments post={value} onChange={setValue} onGone={gone} />
}
const signedIn = (children: React.ReactNode) => (
  <AuthContext.Provider
    value={{ user: { profile: { sub: 'an' } } as never, loading: false, refresh: async () => {} }}
  >
    <MemoryRouter>{children}</MemoryRouter>
  </AuthContext.Provider>
)
async function open(...items: PostComment[]) {
  service.list.mockResolvedValue({ items, nextCursor: null })
  const view = render(signedIn(<Harness initial={post({ commentCount: items.length })} />))
  await act(async () => {})
  return view
}

const field = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /Viết/ })
const form = (box: HTMLElement = field()) => box.closest('form')!
const type = (value: string, box = field()) => fireEvent.change(box, { target: { value } })
const pick = (files: File[], box = field()) =>
  act(async () => {
    fireEvent.change(form(box).querySelector('input[type=file]')!, { target: { files } })
  })
const click = (name: string | RegExp) =>
  act(async () => void fireEvent.click(screen.getByRole('button', { name })))
const send = () => click('Gửi bình luận')
const alerts = () =>
  screen
    .queryAllByRole('alert')
    .map((it) => it.textContent)
    .join(' ')
const card = (id: string) => document.querySelector<HTMLElement>(`[data-comment="${id}"]`)!
const edit = async (id: string) => {
  fireEvent.click(within(card(id)).getByRole('button', { name: 'Tuỳ chọn bình luận' }))
  await click('Chỉnh sửa')
  return screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Sửa bình luận' })
}
const withPicture = (more: Partial<PostComment> = {}) =>
  comment('c1', { attachment: testFile('a0'), ...more })
const failed = testFile('a0', { status: 'FAILED', error: 'INVALID_FILE', small: null })

describe('a picture in a comment', () => {
  let slots = 0
  beforeAll(() => {
    URL.createObjectURL = () => 'blob:x'
    URL.revokeObjectURL = () => {}
    HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
      this.open = true
    }
    HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
      this.open = false
    }
  })
  beforeEach(() => {
    vi.resetAllMocks()
    slots = 0
    service.replies.mockResolvedValue({ items: [], nextCursor: null })
    uploads.mockImplementation(async (files) =>
      files.map(() => {
        const id = `a${++slots}`
        return { attachmentId: id, uploadUrl: `https://kho/${id}`, expiresAt: '' }
      }),
    )
    put.mockResolvedValue()
    service.create.mockResolvedValue(comment('c9'))
  })
  afterEach(cleanup)

  it('sends a picture alone, uploaded first, and clears the tray', async () => {
    await open()
    await pick([file('a.jpg')])
    expect(form().dataset.unsent).toBe('true')

    await send()

    expect(uploads).toHaveBeenCalledWith([{ kind: 'IMAGE', contentType: 'image/jpeg', size: 100 }])
    expect(service.create.mock.calls[0][1]).toMatchObject({ text: '', attachmentId: 'a1' })
    expect(screen.queryByRole('button', { name: 'Bỏ ảnh' })).toBeNull()
    expect(form().dataset.unsent).toBeUndefined()
  })

  it.each([
    ['a video', file('v.mp4', 'video/mp4'), 'Bình luận chỉ kèm được ảnh'],
    ['a second picture', file('b.jpg'), 'Mỗi bình luận chỉ kèm một ảnh'],
    ['another type', file('b.gif', 'image/gif'), 'Chỉ nhận ảnh JPG, PNG hoặc WebP'],
    ['over 10 MB', file('b.jpg', 'image/jpeg', 10 * 1024 * 1024 + 1), 'Quá 10 MB'],
    ['too many pixels', file('huge.jpg'), 'Quá 52 triệu điểm ảnh'],
  ])('refuses %s with the reason and keeps what is there', async (name, bad, reason) => {
    await open()
    // Kiểm điểm ảnh chạy trước khi ô còn trống mới có nghĩa.
    if (name !== 'too many pixels') await pick([file('good.jpg')])
    await pick([bad])

    expect(alerts()).toContain(reason)
    expect(screen.queryAllByRole('button', { name: 'Bỏ ảnh' })).toHaveLength(
      name === 'too many pixels' ? 0 : 1,
    )
    expect(uploads).not.toHaveBeenCalled()
  })

  it('takes a pasted picture, and takes it away again', async () => {
    await open()
    await act(async () => {
      fireEvent.paste(field(), { clipboardData: { files: [file('a.jpg')], getData: () => '' } })
    })
    await click('Bỏ ảnh')

    expect(form().dataset.unsent).toBeUndefined()
    type('chữ')
    await send()
    expect(uploads).not.toHaveBeenCalled()
  })

  it('does not upload again after an error and retries with the same id', async () => {
    service.create.mockRejectedValueOnce({ status: 0 })
    await open()
    await pick([file('a.jpg')])
    type('chữ')
    await send()
    expect(alerts()).toContain('mất kết nối')

    await click('Thử lại')

    expect(uploads).toHaveBeenCalledTimes(1)
    expect(put).toHaveBeenCalledTimes(1)
    const [first, second] = service.create.mock.calls
    expect(second[1].clientCommentId).toBe(first[1].clientCommentId)
    expect(second[1].attachmentId).toBe('a1')
  })

  it('uploads once more when the server does not find the file', async () => {
    service.create.mockRejectedValueOnce({ status: 409, code: 'UPLOAD_MISSING' })
    await open()
    await pick([file('a.jpg')])
    await send()

    expect(service.create).toHaveBeenCalledTimes(2)
    const [first, second] = service.create.mock.calls
    expect(second[1].attachmentId).toBe('a2')
    expect(second[1].clientCommentId).toBe(first[1].clientCommentId)
  })

  it('shows progress and sends nothing when the dialog is asked to close', async () => {
    let finish = () => {}
    let signal: AbortSignal | undefined
    put.mockImplementation((_url, _file, loaded, given) => {
      signal = given
      loaded(40)
      return new Promise<void>((done) => (finish = done))
    })
    service.list.mockResolvedValue({ items: [], nextCursor: null })
    render(
      signedIn(<PostDialog post={post()} onChange={vi.fn()} onRemove={vi.fn()} onClose={closed} />),
    )
    await act(async () => {})
    await pick([file('a.jpg')])
    await send()
    expect(screen.getByRole('progressbar').getAttribute('aria-valuenow')).toBe('40')

    await click('Đóng')
    await act(async () => finish())

    expect(signal!.aborted).toBe(true)
    expect(service.create).not.toHaveBeenCalled()
    await click('Viết tiếp')
    expect(screen.getByRole('button', { name: 'Bỏ ảnh' })).toBeTruthy()
    await click('Đóng')
    await click('Bỏ bình luận')
    expect(closed).toHaveBeenCalled()
  })

  it('cancels the upload when editing is given up', async () => {
    let signal: AbortSignal | undefined
    put.mockImplementation((_url, _file, _loaded, given) => {
      signal = given
      return new Promise<void>(() => {})
    })
    await open(comment('c1'))
    const box = await edit('c1')
    await pick([file('a.jpg')], box)
    await click('Lưu')

    await click('Huỷ sửa')

    expect(signal!.aborted).toBe(true)
    expect(service.update).not.toHaveBeenCalled()
  })

  it('keeps the picture when only the text is corrected', async () => {
    service.update.mockResolvedValue(withPicture({ text: 'sửa', version: 2 }))
    await open(withPicture())
    type('sửa', await edit('c1'))
    await click('Lưu')

    expect(service.update).toHaveBeenCalledWith('c1', {
      version: 1,
      text: 'sửa',
      attachmentId: 'a0',
      mentions: undefined,
    })
  })

  it('takes the picture away, but never leaves nothing', async () => {
    service.update.mockResolvedValue(comment('c1', { version: 2 }))
    await open(withPicture())
    const box = await edit('c1')
    await click('Bỏ ảnh')
    await click('Lưu')

    expect(service.update.mock.calls[0][1].attachmentId).toBeUndefined()
    expect(box.isConnected).toBe(false)
    cleanup()

    await open(withPicture({ text: '' }))
    await edit('c1')
    await click('Bỏ ảnh')
    await click('Lưu')
    expect(service.update).toHaveBeenCalledTimes(1)
  })

  it('replaces the picture', async () => {
    service.update.mockResolvedValue(withPicture({ version: 2 }))
    await open(withPicture())
    const box = await edit('c1')
    await pick([file('b.jpg')], box)
    expect(alerts()).toContain('Mỗi bình luận chỉ kèm một ảnh')
    await click('Bỏ ảnh')
    await pick([file('c.jpg')], box)
    await click('Lưu')

    expect(service.update.mock.calls[0][1].attachmentId).toBe('a1')
  })

  it('shows the picture small, and waiting until it is processed', async () => {
    await open(
      withPicture(),
      comment('c2', {
        attachment: testFile('b', { status: 'PROCESSING', small: null, medium: null, large: null }),
      }),
    )

    expect(card('c1').querySelector('[data-picture]')!.getAttribute('src')).toContain('/a0/480')
    expect(within(card('c2')).getByText('Đang xử lý ảnh')).toBeTruthy()
  })

  it('reads a comment again when the server says its picture is ready', async () => {
    const waiting = testFile('a0', { status: 'PROCESSING', small: null })
    let answer = (_: unknown) => {}
    service.get.mockReturnValueOnce(new Promise((done) => (answer = done)) as never)
    service.get.mockResolvedValue({ comment: withPicture(), root: null })
    await open(withPicture({ attachment: waiting }))

    await act(async () => postSignals.tell({ postId: 'p1', commentId: null }))
    expect(service.get).not.toHaveBeenCalled()
    await act(async () => postSignals.tell({ postId: 'p1', commentId: 'c1' }))
    await act(async () => postSignals.tell({ postId: 'p1', commentId: 'c1' }))
    await act(async () => answer({ comment: withPicture({ attachment: waiting }), root: null }))

    expect(service.get).toHaveBeenCalledTimes(2)
    expect(card('c1').querySelector('[data-picture]')).toBeTruthy()
  })

  it('never puts an older version over a newer one', async () => {
    service.get.mockResolvedValue({ comment: comment('c1', { text: 'cũ' }), root: null })
    await open(comment('c1', { text: 'mới', version: 2 }))

    await act(async () => postSignals.tell({ postId: 'p1', commentId: 'c1' }))

    expect(card('c1').textContent).toContain('mới')
  })

  it('lets a comment leave when an expired link cannot be renewed', async () => {
    service.get.mockRejectedValue({ status: 404, code: 'COMMENT_UNAVAILABLE' })
    await open(withPicture())

    await act(async () => fireEvent.error(card('c1').querySelector('[data-picture]')!))

    expect(card('c1')).toBeNull()
  })

  it('says so when the only picture of somebody else’s comment is missing', async () => {
    await open(comment('c1', { text: '' }), comment('c2', { text: 'có chữ' }))

    expect(within(card('c1')).queryByText('Ảnh không hiển thị được')).not.toBeNull()
    expect(within(card('c2')).queryByText('Ảnh không hiển thị được')).toBeNull()
  })

  it('lets the writer drop a failed picture', async () => {
    service.update.mockResolvedValue(comment('c1', { version: 2 }))
    await open(withPicture({ attachment: failed }))

    await click('Bỏ mục này')

    expect(service.update).toHaveBeenCalledWith('c1', {
      version: 1,
      text: 'chữ c1',
      attachmentId: undefined,
      mentions: undefined,
    })
    expect(screen.queryByRole('button', { name: 'Bỏ mục này' })).toBeNull()
  })

  it('says to write or delete when nothing would remain', async () => {
    service.update.mockRejectedValue({ status: 400 })
    await open(withPicture({ text: '', attachment: failed }))

    await click('Bỏ mục này')

    expect(alerts()).toMatch(/viết thêm chữ hoặc xoá bình luận/i)
    expect(alerts()).not.toContain('bài')
  })
})
