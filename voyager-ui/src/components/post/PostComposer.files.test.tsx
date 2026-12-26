import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostComposer } from '@/components/post/PostComposer'
import { testFile, testVideo } from '@/components/post/testFiles'
import { testPost } from '@/components/post/testPost'
import { postService } from '@/services/postService'
import { socialService } from '@/services/socialService'
import { uploadService } from '@/services/uploadService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: {
    create: vi.fn(),
    get: vi.fn(),
    update: vi.fn(),
    remove: vi.fn(),
    requestUploads: vi.fn(),
  },
}))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/uploadService', () => ({ uploadService: { put: vi.fn() } }))
// jsdom không giải mã ảnh, video: tên file nói câu trả lời.
vi.mock('@/utils/pictures', async (real) => ({
  ...(await real()),
  checkPicture: async (file: File) =>
    file.name.startsWith('huge') ? { reason: 'Quá 52 triệu điểm ảnh' } : { width: 4, height: 3 },
}))
vi.mock('@/utils/video', async (real) => ({
  ...(await real()),
  checkVideo: async () => ({ width: 16, height: 9, durationMs: 5000 }),
}))
const posts = vi.mocked(postService)
const put = vi.mocked(uploadService.put)

const file = (name: string, type = 'image/jpeg', size = 100) => {
  const made = new File(['x'], name, { type })
  Object.defineProperty(made, 'size', { value: size })
  return made
}
const video = (name: string) => file(name, 'video/mp4')
const pictures = (n: number) => Array.from({ length: n }, (_, i) => file(`p${i + 1}.jpg`))

const onClose = vi.fn()
const onSaved = vi.fn()
const input = () => document.querySelector<HTMLInputElement>('input[type=file]')!
const pick = (...files: File[]) =>
  act(async () => void fireEvent.change(input(), { target: { files } }))
const button = (name: string | RegExp) => screen.getByRole('button', { name }) as HTMLButtonElement
const click = (name: string | RegExp) => act(async () => void fireEvent.click(button(name)))
const off = () => button(/^(Đăng|Lưu)$/).getAttribute('aria-disabled') === 'true'
const removers = () => screen.queryAllByRole('button', { name: /^Bỏ (ảnh|video|mục)/ })
const alerts = () =>
  screen
    .getAllByRole('alert')
    .map((it) => it.textContent)
    .join(' ')

async function open(post?: Post) {
  vi.mocked(userService.getMe).mockResolvedValue({
    displayName: 'Minh Anh',
    avatar: { url512: null, url128: null },
    visibility: 'MEMBERS',
  } as never)
  const view = render(<PostComposer post={post} onClose={onClose} onSaved={onSaved} />)
  await act(async () => {})
  return view
}

describe('PostComposer with pictures and videos', () => {
  let slots = 0
  beforeAll(() => {
    URL.createObjectURL = () => 'blob:x'
    URL.revokeObjectURL = () => {}
  })
  beforeEach(() => {
    vi.resetAllMocks()
    slots = 0
    posts.requestUploads.mockImplementation(async (files) =>
      files.map((_) => {
        const id = `a${++slots}`
        return { attachmentId: id, uploadUrl: `https://kho/${id}`, expiresAt: '' }
      }),
    )
    put.mockResolvedValue()
    posts.create.mockImplementation(async (body) =>
      testPost({
        text: body.text,
        visibility: body.visibility,
        attachments: (body.attachmentIds ?? []).map((id) => testFile(id)),
      }),
    )
  })
  afterEach(cleanup)

  it('uploads in the order chosen and then posts once, without any text', async () => {
    await open()
    expect(off()).toBe(true)
    await pick(file('a.png', 'image/png'), video('b.mp4'), file('c.jpg'))
    expect(input().accept).toContain('video/webm')

    await click('Đăng')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.requestUploads.mock.calls[0][0].map((it) => it.kind)).toEqual([
      'IMAGE',
      'VIDEO',
      'IMAGE',
    ])
    expect(posts.create).toHaveBeenCalledTimes(1)
    expect(posts.create.mock.calls[0][0]).toMatchObject({
      text: '',
      attachmentIds: ['a1', 'a2', 'a3'],
    })
  })

  it.each([
    ['another type', file('x.gif', 'image/gif'), 'Chỉ nhận ảnh JPG, PNG hoặc WebP'],
    ['over 10 MB', file('x.jpg', 'image/jpeg', 10 * 1024 * 1024 + 1), 'Quá 10 MB'],
    ['too many pixels', file('huge.jpg'), 'Quá 52 triệu điểm ảnh'],
    ['a video over 100 MB', file('x.mp4', 'video/mp4', 100 * 1024 * 1024 + 1), 'Quá 100 MB'],
    ['a second video', video('two.mp4'), 'Mỗi bài chỉ có một video'],
  ])('refuses %s before any upload and keeps the good ones', async (_, bad, reason) => {
    await open()
    await pick(video('one.mp4'), file('good.jpg'), bad)

    expect(alerts()).toContain(reason)
    expect(removers()).toHaveLength(2)
    expect(posts.requestUploads).not.toHaveBeenCalled()
  })

  it('takes ten items and says why the eleventh is left out', async () => {
    await open()
    await pick(...pictures(11))

    expect(removers()).toHaveLength(10)
    expect(screen.getByText(/Mỗi bài tối đa 10 mục/)).toBeTruthy()
    await click('Đăng')
    expect(posts.requestUploads.mock.calls[0][0]).toHaveLength(10)
  })

  it('takes one away', async () => {
    await open()
    await pick(file('a.jpg'), file('b.png', 'image/png'))
    await click('Bỏ ảnh 1')

    await click('Đăng')

    expect(posts.requestUploads.mock.calls[0][0].map((it) => it.contentType)).toEqual(['image/png'])
  })

  it('takes files pasted and dropped, and leaves pasted text alone', async () => {
    await open()
    const box = screen.getByRole('textbox')
    await act(async () => {
      fireEvent.paste(box, { clipboardData: { files: [file('a.jpg')], getData: () => '' } })
      fireEvent.paste(box, { clipboardData: { files: [file('t.jpg')], getData: () => 'chữ' } })
      fireEvent.drop(box, { dataTransfer: { files: [file('b.jpg')], types: ['Files'] } })
    })

    expect(removers()).toHaveLength(2)
  })

  it('shows the progress of each item', async () => {
    let finish = () => {}
    put.mockImplementation((url, _file, loaded) => {
      loaded(url.endsWith('a1') ? 100 : 40)
      return new Promise<void>((done) => (finish = done))
    })
    await open()
    await pick(...pictures(2))
    await click('Đăng')

    expect(
      screen.getAllByRole('progressbar').map((it) => it.getAttribute('aria-valuenow')),
    ).toEqual(['100', '40'])
    expect(removers()).toHaveLength(0)
    // Mức xem đã chốt theo lượt gửi này.
    expect(button(/^Người xem:/).matches(':disabled')).toBe(true)
    expect(posts.create).not.toHaveBeenCalled()
    await act(async () => finish())
  })

  it('keeps what is already uploaded after a lost connection', async () => {
    put.mockImplementation(async (url) => {
      if (url.endsWith('a2')) throw { status: 0 }
    })
    await open()
    await pick(...pictures(2))
    await click('Đăng')

    expect(alerts()).toContain('Chưa đăng được')
    expect(removers()).toHaveLength(2)
    expect(posts.create).not.toHaveBeenCalled()

    await click('Đăng')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.requestUploads.mock.calls[1][0]).toHaveLength(1)
    expect(posts.create.mock.calls[0][0].attachmentIds).toEqual(['a1', 'a3'])
  })

  it('uploads the missing ones again when the server does not find them', async () => {
    posts.create.mockRejectedValueOnce({
      status: 409,
      code: 'UPLOAD_MISSING',
      attachmentIds: ['a2'],
    })
    await open()
    await pick(...pictures(2))
    await click('Đăng')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.requestUploads.mock.calls[1][0]).toHaveLength(1)
    expect(posts.create.mock.calls[1][0].attachmentIds).toEqual(['a1', 'a3'])
    expect(posts.create.mock.calls[1][0].clientPostId).toBe(
      posts.create.mock.calls[0][0].clientPostId,
    )
  })

  it('gives up after one more try', async () => {
    posts.create.mockRejectedValue({ status: 409, code: 'UPLOAD_MISSING' })
    await open()
    await pick(...pictures(1))
    await click('Đăng')

    await waitFor(() => expect(alerts()).toContain('Chưa đăng được'))
    expect(posts.create).toHaveBeenCalledTimes(2)
  })

  it('names the time when the video limit is reached', async () => {
    posts.requestUploads.mockRejectedValue({
      status: 429,
      code: 'VIDEO_LIMIT',
      retryAt: new Date(Date.now() + 60_000).toISOString(),
    })
    await open()
    await pick(video('v.mp4'))
    await click('Đăng')

    expect(alerts()).toMatch(/20 video trong 24 giờ.*Đăng tiếp được lúc \d{2}:\d{2}/)
    expect(removers()).toHaveLength(1)
  })

  it('posts nothing when closed during the upload', async () => {
    let finish = () => {}
    let signal: AbortSignal | undefined
    put.mockImplementation((_url, _file, _loaded, given) => {
      signal = given
      return new Promise<void>((done) => (finish = done))
    })
    await open()
    await pick(...pictures(1))
    await click('Đăng')

    await click('Đóng')
    expect(signal!.aborted).toBe(true)
    await click('Bỏ bài')
    await act(async () => finish())

    expect(onClose).toHaveBeenCalled()
    expect(posts.create).not.toHaveBeenCalled()
  })

  it('brings an earlier stored post up to the files now chosen', async () => {
    posts.create.mockRejectedValueOnce({ status: 0 })
    posts.create.mockResolvedValue(testPost({ text: '', attachments: [testFile('a1')] }))
    posts.update.mockResolvedValue(testPost({ version: 2 }))
    await open()
    await pick(...pictures(1))
    await click('Đăng')
    await pick(file('more.jpg'))
    await click('Đăng')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.update.mock.calls[0][1].attachmentIds).toEqual(['a1', 'a2'])
  })

  it('takes items away and adds new ones when editing, ten in total', async () => {
    const stored = [testVideo('v'), ...Array.from({ length: 7 }, (_, i) => testFile(`s${i}`))]
    posts.update.mockResolvedValue(testPost({ version: 2 }))
    await open(testPost({ attachments: stored }))
    expect(removers()).toHaveLength(8)

    await click('Bỏ ảnh 2')
    await pick(video('two.mp4'), ...pictures(4))

    expect(alerts()).toContain('Mỗi bài chỉ có một video')
    expect(removers().filter((it) => !it.ariaLabel!.startsWith('Bỏ tệp'))).toHaveLength(10)
    expect(screen.getByText(/Mỗi bài tối đa 10 mục/)).toBeTruthy()
    await click('Lưu')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.update.mock.calls[0][1].attachmentIds).toEqual([
      'v',
      ...[1, 2, 3, 4, 5, 6].map((i) => `s${i}`),
      'a1',
      'a2',
      'a3',
    ])
  })

  it('asks before closing when only the files changed', async () => {
    await open(testPost({ attachments: [testFile('s')] }))
    await click('Bỏ ảnh 1')
    await click('Đóng')

    expect(onClose).not.toHaveBeenCalled()
    expect(button('Bỏ thay đổi')).toBeTruthy()
  })

  it('sends files and mentioned people in one request', async () => {
    const { author } = testPost()
    const friend = { ...author, userId: 'u2', username: 'ha', displayName: 'Lê Thu Hà' }
    vi.mocked(socialService.getConnections).mockResolvedValue({
      items: [friend],
      total: 1,
    } as never)
    await open()
    await pick(file('a.jpg'))
    const box = screen.getByRole('textbox') as HTMLTextAreaElement
    await act(async () => void fireEvent.change(box, { target: { value: '@ha' } }))
    await act(async () => void fireEvent.click(await screen.findByRole('option')))
    await click('Đăng')

    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.create.mock.calls[0][0]).toMatchObject({
      text: '@[1] ',
      mentions: [{ number: 1, userId: 'u2' }],
      attachmentIds: ['a1'],
    })
    expect(posts.update).not.toHaveBeenCalled()
  })

  it('offers no files while sharing a post to my page', async () => {
    vi.mocked(userService.getMe).mockResolvedValue({
      displayName: 'Minh Anh',
      visibility: 'MEMBERS',
    } as never)
    render(
      <MemoryRouter>
        <PostComposer shared={testPost({ id: 'goc' })} onClose={onClose} onSaved={onSaved} />
      </MemoryRouter>,
    )
    await act(async () => {})
    expect(screen.queryByRole('button', { name: /Ảnh\/video/ })).toBeNull()
    const pasted = new File(['x'], 'a.png', { type: 'image/png' })
    await act(
      async () =>
        void fireEvent.paste(screen.getByRole('textbox'), {
          clipboardData: { files: [pasted], getData: () => '' },
        }),
    )
    expect(removers()).toHaveLength(0)
    await click('Đăng')
    expect(posts.create.mock.calls[0][0]).toMatchObject({ sharedPostId: 'goc', text: '' })
    expect(posts.create.mock.calls[0][0]).not.toHaveProperty('attachmentIds')
  })

  it('offers no files for a shared post', async () => {
    await open(testPost({ sharedPost: { available: false, post: null } }))
    expect(screen.queryByRole('button', { name: 'Ảnh/video' })).toBeNull()
    expect(document.querySelector('input[type=file]')).toBeNull()
  })
})
