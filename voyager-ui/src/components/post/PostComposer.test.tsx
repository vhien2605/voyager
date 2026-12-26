import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ComposerBox } from '@/components/post/ComposerBox'
import { PostComposer } from '@/components/post/PostComposer'
import { testPost } from '@/components/post/testPost'
import { postService } from '@/services/postService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
const posts = vi.mocked(postService)
const users = vi.mocked(userService)

const me = (visibility: string) =>
  ({ displayName: 'Minh Anh', avatar: { url512: null, url128: null }, visibility }) as never
const onClose = vi.fn()
const onSaved = vi.fn()

const box = () => screen.getByRole('textbox') as HTMLTextAreaElement
const type = (value: string) => fireEvent.change(box(), { target: { value } })
const button = (name: string | RegExp) => screen.getByRole('button', { name }) as HTMLButtonElement
const off = (name: string) => button(name).getAttribute('aria-disabled') === 'true'
const click = (name: string | RegExp) => fireEvent.click(button(name))
const level = () => button(/^Người xem:/).getAttribute('aria-label')
const choose = (name: RegExp) => {
  click(/^Người xem:/)
  fireEvent.click(screen.getByRole('radio', { name }))
}

async function open(post?: Post, profile = 'MEMBERS') {
  users.getMe.mockResolvedValue(me(profile))
  render(<PostComposer post={post} onClose={onClose} onSaved={onSaved} />)
  await act(async () => {})
}

describe('PostComposer', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it.each([
    ['MEMBERS', 'Người xem: Công khai'],
    ['FRIENDS', 'Người xem: Bạn bè'],
    ['ONLY_ME', 'Người xem: Chỉ mình tôi'],
  ])('starts from the level of the profile %s', async (profile, shown) => {
    await open(undefined, profile)
    expect(level()).toBe(shown)
  })

  it('does not post before a level is known', async () => {
    users.getMe.mockRejectedValue({ status: 503 })
    render(<PostComposer onClose={onClose} onSaved={onSaved} />)
    await act(async () => {})
    type('chào')

    expect(off('Đăng')).toBe(true)
    click('Đăng')
    expect(posts.create).not.toHaveBeenCalled()

    choose(/^Bạn bè/)
    expect(off('Đăng')).toBe(false)
  })

  it('explains each level', async () => {
    await open()
    click(/^Người xem:/)
    const rows = screen.getAllByRole('radio').map((it) => it.closest('label')!.textContent)
    expect(rows).toHaveLength(3)
    for (const row of rows) expect(row!.length).toBeGreaterThan(25)
  })

  it('cannot post an empty or too long text, and counts near the limit', async () => {
    await open()
    expect(off('Đăng')).toBe(true)
    type('  \n ')
    expect(off('Đăng')).toBe(true)
    type('a'.repeat(4000))
    expect(screen.queryByText(/ký tự/)).toBeNull()
    type('a'.repeat(4990))
    expect(screen.getByText('Còn 10 ký tự')).toBeTruthy()
    // 5.000 biểu tượng là 5.000 ký tự.
    type('😀'.repeat(5000))
    expect(off('Đăng')).toBe(false)
    type('a'.repeat(5001))
    expect(screen.getByText('Vượt quá 1 ký tự')).toBeTruthy()
    expect(off('Đăng')).toBe(true)
  })

  it('sends once on a double click, gives the post back and closes', async () => {
    let answer = (_: Post) => {}
    posts.create.mockReturnValue(new Promise((done) => (answer = done)))
    await open()
    type('Chào Huế')
    choose(/^Bạn bè/)

    click('Đăng')
    click('Đăng')

    expect(posts.create).toHaveBeenCalledTimes(1)
    expect(posts.create).toHaveBeenCalledWith({
      clientPostId: expect.any(String),
      text: 'Chào Huế',
      visibility: 'FRIENDS',
    })
    const made = testPost({ text: 'Chào Huế', visibility: 'FRIENDS' })
    await act(async () => answer(made))
    expect(onSaved).toHaveBeenCalledWith(made)
    expect(onClose).toHaveBeenCalled()
  })

  it.each([{ status: 0 }, { status: 409 }, { status: 503 }])(
    'keeps text and level after $status and retries with the same id',
    async (failure) => {
      posts.create.mockRejectedValueOnce(failure)
      posts.create.mockResolvedValue(testPost({ text: 'chữ', visibility: 'ONLY_ME' }))
      await open()
      type('chữ')
      choose(/^Chỉ mình tôi/)
      click('Đăng')

      expect((await screen.findByRole('alert')).textContent).toContain('Chưa đăng được')
      expect(box().value).toBe('chữ')
      expect(level()).toBe('Người xem: Chỉ mình tôi')
      expect(onClose).not.toHaveBeenCalled()

      click('Đăng')
      await waitFor(() => expect(onClose).toHaveBeenCalled())
      const [first, second] = posts.create.mock.calls
      expect(second[0].clientPostId).toBe(first[0].clientPostId)
      expect(posts.update).not.toHaveBeenCalled()
    },
  )

  it('uses another id for another composer', async () => {
    posts.create.mockRejectedValue({ status: 0 })
    for (let i = 0; i < 2; i++) {
      await open()
      type('chữ')
      click('Đăng')
      cleanup()
    }
    const [first, second] = posts.create.mock.calls
    expect(second[0].clientPostId).not.toBe(first[0].clientPostId)
  })

  it('brings the stored post up to date when an earlier send had already saved it', async () => {
    // Lần gửi đầu đã lưu ở mức Công khai nhưng mất câu trả lời; người dùng thu hẹp rồi bấm lại.
    posts.create.mockRejectedValueOnce({ status: 0 })
    posts.create.mockResolvedValue(testPost({ text: 'chữ', visibility: 'PUBLIC' }))
    const updated = testPost({ text: 'chữ', visibility: 'ONLY_ME', version: 2 })
    posts.update.mockResolvedValue(updated)
    await open()
    type('chữ')
    click('Đăng')
    await screen.findByRole('alert')

    choose(/^Chỉ mình tôi/)
    click('Đăng')

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(updated))
    expect(posts.update).toHaveBeenCalledWith('p1', {
      version: 1,
      text: 'chữ',
      visibility: 'ONLY_ME',
      attachmentIds: [],
    })
    expect(onSaved).toHaveBeenCalledTimes(1)
  })

  it.each([
    ['today', 2 * 60_000, /Đăng tiếp được lúc \d{2}:\d{2}\.$/],
    ['another day', 3 * 86_400_000, /Đăng tiếp được lúc \d{2}:\d{2} \d{2}\/\d{2}\/\d{4}\.$/],
  ])('says when one can post again (%s)', async (_, later, words) => {
    vi.useFakeTimers({ now: new Date(2026, 0, 5, 10, 0), toFake: ['Date'] })
    posts.create.mockRejectedValue({
      status: 429,
      code: 'POST_LIMIT',
      retryAt: new Date(Date.now() + later).toISOString(),
    })
    await open()
    type('chữ')
    click('Đăng')

    const alert = await screen.findByRole('alert')
    expect(alert.textContent).toContain('Bạn đã đăng 50 bài trong 24 giờ.')
    expect(alert.textContent).toMatch(words)
    expect(box().value).toBe('chữ')
    vi.useRealTimers()
  })

  it('closes at once when nothing was written', async () => {
    await open()
    click('Đóng')
    expect(onClose).toHaveBeenCalled()
  })

  it('asks before throwing away what was written', async () => {
    await open()
    type('đang viết')
    click('Đóng')
    expect(onClose).not.toHaveBeenCalled()

    click('Viết tiếp')
    expect(box().value).toBe('đang viết')
    click('Đóng')
    click('Bỏ bài')
    expect(onClose).toHaveBeenCalled()
  })

  it('edits with the version it was opened with', async () => {
    posts.update.mockResolvedValue(testPost({ visibility: 'ONLY_ME', version: 2 }))
    await open(testPost(), 'FRIENDS')
    expect(box().value).toBe('Sáng nay lên Sơn Trà.')
    // Sửa thì giữ mức của bài, không theo hồ sơ.
    expect(level()).toBe('Người xem: Công khai')
    click('Đóng')
    expect(onClose).toHaveBeenCalledTimes(1)

    choose(/^Chỉ mình tôi/)
    click('Lưu')

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(posts.update).toHaveBeenCalledWith('p1', {
      version: 1,
      text: 'Sáng nay lên Sơn Trà.',
      visibility: 'ONLY_ME',
      attachmentIds: [],
    })
    expect(posts.create).not.toHaveBeenCalled()
  })

  it('shows the newer version before saving over it, and keeps the typed text', async () => {
    posts.update.mockRejectedValueOnce({ status: 409, code: 'VERSION_CONFLICT' })
    posts.update.mockResolvedValue(testPost({ text: 'của tôi', version: 3 }))
    // Thiết bị kia vừa sửa chữ và thu hẹp người xem.
    posts.get.mockResolvedValue(testPost({ text: 'bản kia', visibility: 'ONLY_ME', version: 2 }))
    await open(testPost())
    type('của tôi')
    click('Lưu')

    const alert = await screen.findByRole('alert')
    expect(alert.textContent).toContain('thiết bị khác')
    expect(screen.getByText('bản kia')).toBeTruthy()
    expect(box().value).toBe('của tôi')
    expect(posts.update).toHaveBeenCalledTimes(1)
    // Người dùng chưa đụng vào mức xem thì không được mở rộng lại nó.
    expect(level()).toBe('Người xem: Chỉ mình tôi')

    click('Lưu')
    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(posts.update).toHaveBeenLastCalledWith('p1', {
      version: 2,
      text: 'của tôi',
      visibility: 'ONLY_ME',
      attachmentIds: [],
    })
  })

  it('says that a post deleted meanwhile is gone, and keeps the text', async () => {
    posts.update.mockRejectedValue({ status: 404, code: 'POST_UNAVAILABLE' })
    await open(testPost())
    type('của tôi')
    click('Lưu')

    expect((await screen.findByRole('alert')).textContent).toContain('Bài viết không còn xem được')
    expect(box().value).toBe('của tôi')
  })
})

describe('ComposerBox', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('invites by name, opens the composer and hands over the new post', async () => {
    users.getMe.mockResolvedValue(me('MEMBERS'))
    const made = testPost({ text: 'chữ' })
    posts.create.mockResolvedValue(made)
    const onPosted = vi.fn()
    render(<ComposerBox onPosted={onPosted} />)

    fireEvent.click(
      await screen.findByRole('button', { name: 'Minh Anh ơi, chuyến đi của bạn thế nào?' }),
    )
    await act(async () => {})
    type('chữ')
    click('Đăng')

    await waitFor(() => expect(onPosted).toHaveBeenCalledWith(made))
    expect(screen.queryByRole('dialog')).toBeNull()
  })
})
