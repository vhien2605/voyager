import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { useState } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Comments } from '@/components/post/Comments'
import { comment, post, someone, tokenOf } from '@/components/post/testComments'
import { AuthContext } from '@/contexts/authContext'
import { commentService } from '@/services/commentService'
import { moderationService } from '@/services/moderationService'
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
vi.mock('@/components/post/ReactionButton', () => ({
  ReactionButton: ({ target }: { target: { type: string; id: string } }) => (
    <button type="button">
      Thích {target.type} {target.id}
    </button>
  ),
}))
vi.mock('@/components/post/ReactionSummary', () => ({ ReactionSummary: () => null }))

vi.mock('@/services/moderationService', () => ({
  moderationService: { removePost: vi.fn(), removeComment: vi.fn() },
}))
const service = vi.mocked(commentService)
const gone = vi.fn()
const at = (minute: number) => `2026-12-20T08:${String(minute).padStart(2, '0')}:00Z`
const page = (items: PostComment[], nextCursor: string | null = null) => ({ items, nextCursor })

let shown: Post
function Harness({ initial, focusId }: { initial: Post; focusId?: string }) {
  const [value, setValue] = useState(initial)
  shown = value
  return <Comments post={value} onChange={setValue} onGone={gone} focusId={focusId} />
}
const open = (
  initial = post(),
  { me = 'toi', role = 'USER', focusId = undefined as string | undefined } = {},
) =>
  render(
    <AuthContext.Provider
      value={{
        user: { profile: { sub: me }, access_token: tokenOf(role) } as never,
        loading: false,
        refresh: async () => {},
      }}
    >
      <MemoryRouter>
        <Harness initial={initial} focusId={focusId} />
      </MemoryRouter>
    </AuthContext.Provider>,
  )

const field = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: /Viết/ })
const type = (value: string, box = field()) => fireEvent.change(box, { target: { value } })
const enter = (box: Element = field(), more = {}) =>
  fireEvent.keyDown(box, { key: 'Enter', ...more })
const button = (name: string | RegExp) => screen.getByRole('button', { name })
const press = (name: string | RegExp) => fireEvent.click(button(name))
const texts = () =>
  [...document.querySelectorAll('[data-comment-text]')].map((it) => it.textContent)
const card = (id: string) => within(document.querySelector<HTMLElement>(`[data-comment="${id}"]`)!)
const menu = (id: string, item: string) => {
  fireEvent.click(card(id).getByRole('button', { name: 'Tuỳ chọn bình luận' }))
  fireEvent.click(card(id).getByRole('button', { name: item }))
}
const send = (text: string) => {
  type(text)
  enter()
}

describe('Comments', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    service.list.mockResolvedValue(page([]))
    service.replies.mockResolvedValue(page([]))
  })
  afterEach(() => {
    cleanup()
    vi.unstubAllGlobals()
  })

  it('shows newest first and keeps each one once while more are loaded', async () => {
    service.list
      .mockResolvedValueOnce(page([comment('c3', { createdAt: at(3) })], 'next'))
      .mockResolvedValueOnce(
        page([comment('c3', { createdAt: at(3) }), comment('c1', { createdAt: at(1) })]),
      )
    service.create.mockResolvedValue(comment('c9', { createdAt: at(9) }))
    open(post({ commentCount: 2 }))
    await screen.findByText('chữ c3')

    send('mới viết')
    await screen.findByText('chữ c9')
    press('Xem thêm bình luận')
    await screen.findByText('chữ c1')

    expect(texts()).toEqual(['chữ c9', 'chữ c3', 'chữ c1'])
    expect(service.list.mock.calls).toEqual([['p1'], ['p1', 'next']])
    expect(shown.commentCount).toBe(3)
    expect(screen.queryByRole('button', { name: 'Xem thêm bình luận' })).toBeNull()
  })

  it('says it is loading, then that there is none', async () => {
    open()
    expect(screen.getByText('Đang tải bình luận…')).toBeTruthy()
    expect(await screen.findByText('Chưa có bình luận nào. Hãy là người đầu tiên.')).toBeTruthy()
  })

  it('offers to load again after a failure', async () => {
    service.list.mockRejectedValueOnce({ status: 503 })
    open()
    await screen.findByText('Chưa tải được bình luận.')
    press('Thử lại')
    expect(await screen.findByText(/Hãy là người đầu tiên/)).toBeTruthy()
    expect(gone).not.toHaveBeenCalled()
  })

  it('tells the owner of the page when the post is gone', async () => {
    service.list.mockRejectedValue({ status: 404, code: 'POST_UNAVAILABLE' })
    open()
    await waitFor(() => expect(gone).toHaveBeenCalled())
  })

  it('loads a branch only when opened, oldest first', async () => {
    service.list.mockResolvedValue(page([comment('c1', { replyCount: 7 })]))
    service.replies
      .mockResolvedValueOnce(page([comment('r1', { rootId: 'c1', createdAt: at(1) })], 'r-next'))
      .mockResolvedValueOnce(page([comment('r2', { rootId: 'c1', createdAt: at(2) })]))
    open()
    await screen.findByText('chữ c1')
    expect(service.replies).not.toHaveBeenCalled()

    press('Xem 7 câu trả lời')
    await screen.findByText('chữ r1')
    press('Xem thêm câu trả lời')
    await screen.findByText('chữ r2')

    expect(texts()).toEqual(['chữ c1', 'chữ r1', 'chữ r2'])
    expect(service.replies.mock.calls).toEqual([
      ['c1', undefined],
      ['c1', 'r-next'],
    ])
  })

  it('answers a reply inside the same branch and names the person', async () => {
    service.list.mockResolvedValue(page([comment('c1', { replyCount: 1 })]))
    const reply = comment('r1', { rootId: 'c1', createdAt: at(1), author: someone('binh', 'Bình') })
    service.replies.mockResolvedValue(page([reply]))
    service.create.mockResolvedValue(comment('r9', { rootId: 'c1', createdAt: at(9) }))
    open(post({ commentCount: 2 }))
    await screen.findByText('chữ c1')
    press('Xem 1 câu trả lời')
    await screen.findByText('chữ r1')

    fireEvent.click(card('r1').getByRole('button', { name: 'Trả lời' }))
    expect(screen.getByText('Đang trả lời Bình')).toBeTruthy()
    await waitFor(() => expect(document.activeElement).toBe(field()))
    send('đúng vậy')
    await screen.findByText('chữ r9')

    expect(service.create.mock.calls[0][1]).toMatchObject({ replyToId: 'r1', text: 'đúng vậy' })
    expect(texts()).toEqual(['chữ c1', 'chữ r1', 'chữ r9'])
    expect(shown.commentCount).toBe(3)
    expect(screen.queryByText(/Đang trả lời/)).toBeNull()
  })

  it('a first reply to a closed branch opens it with the older replies', async () => {
    service.list.mockResolvedValue(page([comment('c1', { replyCount: 1 })]))
    service.replies.mockResolvedValue(page([comment('r1', { rootId: 'c1', createdAt: at(1) })]))
    service.create.mockResolvedValue(comment('r9', { rootId: 'c1', createdAt: at(9) }))
    open()
    await screen.findByText('chữ c1')

    fireEvent.click(card('c1').getByRole('button', { name: 'Trả lời' }))
    send('thêm')
    await screen.findByText('chữ r1')

    expect(texts()).toEqual(['chữ c1', 'chữ r1', 'chữ r9'])
  })

  it('can take away the person answered', async () => {
    service.list.mockResolvedValue(page([comment('c1')]))
    service.create.mockResolvedValue(comment('c2', { createdAt: at(2) }))
    open()
    await screen.findByText('chữ c1')

    fireEvent.click(card('c1').getByRole('button', { name: 'Trả lời' }))
    press('Bỏ trả lời')
    send('riêng')
    await screen.findByText('chữ c2')

    expect(service.create.mock.calls[0][1].replyToId).toBeUndefined()
  })

  it('Enter sends, Shift+Enter and the typing of an input method do not', () => {
    service.create.mockReturnValue(new Promise(() => {}))
    open()
    type('a')
    enter(field(), { shiftKey: true })
    enter(field(), { isComposing: true })
    expect(service.create).not.toHaveBeenCalled()
    enter()
    expect(service.create).toHaveBeenCalledTimes(1)
  })

  it('on a touch keyboard Enter makes a new line and the button sends', () => {
    vi.stubGlobal('matchMedia', (query: string) => ({ matches: query === '(pointer: coarse)' }))
    service.create.mockReturnValue(new Promise(() => {}))
    open()
    type('a')
    enter()
    expect(service.create).not.toHaveBeenCalled()
    press('Gửi bình luận')
    expect(service.create).toHaveBeenCalledTimes(1)
  })

  it('counts near 2,000 and does not send blank or longer text', () => {
    open()
    send('   ')
    type('a'.repeat(1990))
    expect(screen.getByText('Còn 10 ký tự')).toBeTruthy()
    send('a'.repeat(2001))
    expect(screen.getByText('Vượt quá 1 ký tự')).toBeTruthy()
    expect(service.create).not.toHaveBeenCalled()
    send('a'.repeat(2000))
    expect(service.create).toHaveBeenCalledTimes(1)
  })

  it('sends once when sent twice, and keeps the same id until the text is saved', async () => {
    let fail!: (reason: unknown) => void
    service.create.mockImplementationOnce(() => new Promise((_, reject) => (fail = reject)))
    service.create.mockResolvedValue(comment('c1'))
    open()

    send('chào')
    enter()
    expect(service.create).toHaveBeenCalledTimes(1)
    await act(async () => fail({ status: 0 }))

    expect(field().value).toBe('chào')
    press('Thử lại')
    await screen.findByText('chữ c1')
    send('chào')
    await waitFor(() => expect(service.create).toHaveBeenCalledTimes(3))

    const ids = service.create.mock.calls.map(([, body]) => body.clientCommentId)
    expect(ids[1]).toBe(ids[0])
    expect(ids[2]).not.toBe(ids[0])
    await waitFor(() => expect(document.activeElement).toBe(field()))
  })

  it.each([
    [{ status: 0 }, /mất kết nối/, true],
    [{ status: 409, code: 'UPLOAD_MISSING' }, /Chưa gửi được/, true],
    [{ status: 503 }, /Chưa gửi được/, true],
    [
      { status: 429, code: 'COMMENT_LIMIT', retryAt: at(30) },
      /Viết tiếp được từ \d\d:30:00/,
      false,
    ],
  ])('keeps the text after %o', async (error, message, retry) => {
    service.create.mockRejectedValue(error)
    open()
    send('giữ lại')

    expect((await screen.findByRole('alert')).textContent).toMatch(message)
    expect(field().value).toBe('giữ lại')
    expect(!!screen.queryByRole('button', { name: 'Thử lại' })).toBe(retry)
    expect(shown.commentCount).toBe(0)
  })

  it('turns the field into the closed line but keeps the text', async () => {
    service.create.mockRejectedValue({ status: 403, code: 'COMMENTS_CLOSED' })
    open()
    send('chưa kịp gửi')

    expect(await screen.findByText('Người đăng đã tắt bình luận')).toBeTruthy()
    expect(screen.queryByRole('textbox')).toBeNull()
    expect(screen.getByText('chưa kịp gửi')).toBeTruthy()
    expect(shown.commentsOpen).toBe(false)
  })

  it('says the answered comment is no more and keeps the text', async () => {
    service.list.mockResolvedValue(page([comment('c1')]))
    service.create.mockRejectedValue({ status: 404, code: 'COMMENT_UNAVAILABLE' })
    open()
    await screen.findByText('chữ c1')
    fireEvent.click(card('c1').getByRole('button', { name: 'Trả lời' }))
    send('muộn rồi')

    expect((await screen.findByRole('alert')).textContent).toContain('Bình luận này không còn')
    expect(field().value).toBe('muộn rồi')
    expect(screen.queryByText('chữ c1')).toBeNull()
    expect(gone).not.toHaveBeenCalled()
  })

  it('reports a post that is gone while sending', async () => {
    service.create.mockRejectedValue({ status: 404, code: 'POST_UNAVAILABLE' })
    open()
    send('a')
    await waitFor(() => expect(gone).toHaveBeenCalled())
  })

  it('offers edit and delete only to who may', async () => {
    service.list.mockResolvedValue(
      page([comment('c1', { author: someone('toi', 'Tôi') }), comment('c2')]),
    )
    open()
    await screen.findByText('chữ c1')

    expect(card('c2').queryByRole('button', { name: 'Tuỳ chọn bình luận' })).toBeNull()
    fireEvent.click(card('c1').getByRole('button', { name: 'Tuỳ chọn bình luận' }))
    expect(card('c1').getByRole('button', { name: 'Chỉnh sửa' })).toBeTruthy()
    expect(card('c1').getByRole('button', { name: 'Xoá' })).toBeTruthy()
    fireEvent.keyDown(card('c1').getByRole('button', { name: 'Xoá' }), { key: 'Escape' })
    expect(card('c1').queryByRole('button', { name: 'Xoá' })).toBeNull()
    await waitFor(() =>
      expect(document.activeElement).toBe(
        card('c1').getByRole('button', { name: 'Tuỳ chọn bình luận' }),
      ),
    )
  })

  it('the owner of the post may delete but not edit', async () => {
    service.list.mockResolvedValue(page([comment('c2')]))
    open(post(), { me: 'chu' })
    await screen.findByText('chữ c2')

    fireEvent.click(card('c2').getByRole('button', { name: 'Tuỳ chọn bình luận' }))
    expect(card('c2').queryByRole('button', { name: 'Chỉnh sửa' })).toBeNull()
    expect(card('c2').getByRole('button', { name: 'Xoá' })).toBeTruthy()
  })

  const mine = comment('c1', { author: someone('toi', 'Tôi') })

  it('edits in place and marks it', async () => {
    service.list.mockResolvedValue(page([mine]))
    service.update.mockResolvedValue({ ...mine, text: 'đã sửa', version: 2, editedAt: at(5) })
    open()
    await screen.findByText('chữ c1')

    menu('c1', 'Chỉnh sửa')
    const box = screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Sửa bình luận' })
    expect(box.value).toBe('chữ c1')
    await waitFor(() => expect(document.activeElement).toBe(box))
    type('đã sửa', box)
    enter(box)

    expect(await screen.findByText('Đã chỉnh sửa')).toBeTruthy()
    expect(texts()).toEqual(['đã sửa'])
    expect(service.update).toHaveBeenCalledWith('c1', { version: 1, text: 'đã sửa' })
    await waitFor(() =>
      expect(document.activeElement).toBe(
        card('c1').getByRole('button', { name: 'Tuỳ chọn bình luận' }),
      ),
    )
  })

  it('Escape leaves editing without saving', async () => {
    service.list.mockResolvedValue(page([mine]))
    open()
    await screen.findByText('chữ c1')
    menu('c1', 'Chỉnh sửa')

    fireEvent.keyDown(screen.getByRole('textbox', { name: 'Sửa bình luận' }), { key: 'Escape' })

    expect(screen.queryByRole('textbox', { name: 'Sửa bình luận' })).toBeNull()
    expect(service.update).not.toHaveBeenCalled()
  })

  it('keeps the typed text on a version conflict, shows the new one and saves over it', async () => {
    service.list.mockResolvedValue(page([mine]))
    service.update.mockRejectedValueOnce({ status: 409, code: 'VERSION_CONFLICT' })
    service.get.mockResolvedValue({
      comment: { ...mine, text: 'bản ở máy khác', version: 2 },
      root: null,
    })
    service.update.mockResolvedValue({ ...mine, text: 'của tôi', version: 3 })
    open()
    await screen.findByText('chữ c1')
    menu('c1', 'Chỉnh sửa')
    const box = screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Sửa bình luận' })
    type('của tôi', box)
    enter(box)

    expect((await screen.findByRole('alert')).textContent).toContain('bản ở máy khác')
    expect(box.value).toBe('của tôi')
    press('Lưu')
    await waitFor(() => expect(texts()).toEqual(['của tôi']))
    expect(service.update.mock.calls[1]).toEqual(['c1', { version: 2, text: 'của tôi' }])
  })

  it('keeps the typed text when comments were closed during the edit', async () => {
    service.list.mockResolvedValue(page([mine]))
    service.update.mockRejectedValue({ status: 403, code: 'COMMENTS_CLOSED' })
    open()
    await screen.findByText('chữ c1')
    menu('c1', 'Chỉnh sửa')
    const box = screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Sửa bình luận' })
    type('dở dang', box)
    enter(box)

    expect((await screen.findByRole('alert')).textContent).toContain('đã tắt bình luận')
    expect(box.value).toBe('dở dang')
    expect(shown.commentsOpen).toBe(false)
  })

  it('names the replies that go with a comment and lowers the number by all of them', async () => {
    service.list.mockResolvedValue(page([{ ...mine, replyCount: 7 }]))
    service.remove.mockResolvedValue()
    open(post({ commentCount: 10 }))
    await screen.findByText('chữ c1')

    menu('c1', 'Xoá')
    expect(screen.getByText('Xoá bình luận này và 7 câu trả lời?')).toBeTruthy()
    expect(service.remove).not.toHaveBeenCalled()
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Xoá' }))

    await waitFor(() => expect(screen.queryByText('chữ c1')).toBeNull())
    expect(service.remove).toHaveBeenCalledWith('c1')
    expect(shown.commentCount).toBe(2)
    await waitFor(() => expect(document.activeElement).toBe(field()))
  })

  it('deletes one reply and lowers the number by one', async () => {
    service.list.mockResolvedValue(page([comment('c0', { replyCount: 1 })]))
    service.replies.mockResolvedValue(page([{ ...mine, id: 'r1', rootId: 'c0' }]))
    service.remove.mockRejectedValue({ status: 404, code: 'COMMENT_UNAVAILABLE' })
    open(post({ commentCount: 2 }))
    await screen.findByText('chữ c0')
    press('Xem 1 câu trả lời')
    await screen.findByText('chữ c1')

    menu('r1', 'Xoá')
    expect(screen.getByText('Xoá bình luận này?')).toBeTruthy()
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Xoá' }))

    await waitFor(() => expect(screen.queryByText('chữ c1')).toBeNull())
    expect(shown.commentCount).toBe(1)
    expect(screen.queryByRole('button', { name: /câu trả lời/ })).toBeNull()
  })

  it('keeps the comment when deleting fails', async () => {
    service.list.mockResolvedValue(page([mine]))
    service.remove.mockRejectedValue({ status: 503 })
    open()
    await screen.findByText('chữ c1')
    menu('c1', 'Xoá')
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Xoá' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa xoá được')
    expect(screen.getByText('chữ c1')).toBeTruthy()
  })

  it('closed comments: old ones stay, can be reacted to and deleted, nobody writes', async () => {
    service.list.mockResolvedValue(page([mine]))
    open(post({ commentsOpen: false }))
    await screen.findByText('chữ c1')

    expect(screen.getByText('Người đăng đã tắt bình luận')).toBeTruthy()
    expect(screen.queryByRole('textbox')).toBeNull()
    expect(screen.queryByRole('button', { name: 'Trả lời' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Bật lại' })).toBeNull()
    expect(button('Thích comment c1')).toBeTruthy()
    fireEvent.click(card('c1').getByRole('button', { name: 'Tuỳ chọn bình luận' }))
    expect(card('c1').queryByRole('button', { name: 'Chỉnh sửa' })).toBeNull()
    expect(card('c1').getByRole('button', { name: 'Xoá' })).toBeTruthy()
  })

  it('the author can open comments again', async () => {
    service.setCommenting.mockRejectedValueOnce({ status: 503 })
    open(post({ commentsOpen: false }), { me: 'chu' })

    press('Bật lại')
    expect((await screen.findByRole('alert')).textContent).toContain('Chưa bật lại được')
    press('Bật lại')

    await waitFor(() => expect(field()).toBeTruthy())
    expect(service.setCommenting).toHaveBeenLastCalledWith('p1', true)
    expect(shown.commentsOpen).toBe(true)
  })

  it('read only: no field, no answering, no reactions', async () => {
    service.list.mockResolvedValue(page([comment('c1')]))
    open(post({ readOnly: true }))
    await screen.findByText('chữ c1')

    expect(screen.queryByRole('textbox')).toBeNull()
    expect(screen.queryByRole('button', { name: 'Trả lời' })).toBeNull()
    expect(screen.queryByRole('button', { name: /^Thích/ })).toBeNull()
  })

  it('from the bell: the comment is on top with its branch open and highlighted', async () => {
    const scrolled: Element[] = []
    Element.prototype.scrollIntoView = function () {
      scrolled.push(this)
    }
    const root = comment('c1', { createdAt: at(1), replyCount: 2 })
    const reply = comment('r2', { rootId: 'c1', createdAt: at(3) })
    service.list.mockResolvedValue(page([comment('c5', { createdAt: at(5) }), root]))
    service.replies.mockResolvedValue(page([comment('r1', { rootId: 'c1', createdAt: at(2) })]))
    service.get.mockResolvedValue({ comment: reply, root })
    open(post(), { focusId: 'r2' })
    await screen.findByText('chữ r1')
    await screen.findByText('chữ c5')

    expect(texts()).toEqual(['chữ c1', 'chữ r1', 'chữ r2', 'chữ c5'])
    const target = document.querySelector('[data-comment="r2"]')!
    await waitFor(() => expect(target.getAttribute('data-highlighted')).toBe('true'))
    await waitFor(() => expect(scrolled).toContain(target))
    await waitFor(() => expect(document.activeElement).toBe(target))
    delete (Element.prototype as Partial<Element>).scrollIntoView
  })

  it.each([
    ['is not there', () => Promise.reject({ status: 404, code: 'COMMENT_UNAVAILABLE' })],
    [
      'belongs to another post',
      async () => ({ comment: comment('x', { postId: 'p2' }), root: null }),
    ],
  ])('from the bell: says so when the comment %s', async (_, answer) => {
    service.list.mockResolvedValue(page([comment('c5')]))
    service.get.mockImplementation(answer)
    open(post(), { focusId: 'x' })

    expect(await screen.findByText('Bình luận này không còn xem được')).toBeTruthy()
    expect(await screen.findByText('chữ c5')).toBeTruthy()
    expect(texts()).toEqual(['chữ c5'])
    expect(gone).not.toHaveBeenCalled()
  })

  it('shows HTML as text, keeps line breaks and folds long text', async () => {
    const html = '<img src=x onerror=alert(1)>\ndòng hai'
    service.list.mockResolvedValue(
      page([
        comment('c2', { text: html, createdAt: at(2) }),
        comment('c1', { text: 'x'.repeat(600), createdAt: at(1) }),
      ]),
    )
    open()
    await screen.findByRole('button', { name: 'Xem thêm' })

    expect(texts()[0]).toBe(html)
    expect(document.querySelector('img[src="x"]')).toBeNull()
    expect(texts()[1]!.length).toBeLessThan(600)
    press('Xem thêm')
    expect(texts()[1]).toBe('x'.repeat(600))
  })

  it('marks the form while something typed is not sent', async () => {
    service.list.mockResolvedValue(page([comment('c1', { author: someone('toi', 'Tôi') })]))
    open()
    await screen.findByText('chữ c1')
    const unsent = () => document.querySelectorAll('[data-unsent]').length
    expect(unsent()).toBe(0)
    type('dở', field())
    expect(unsent()).toBe(1)
    type('', field())
    expect(unsent()).toBe(0)

    menu('c1', 'Chỉnh sửa')
    expect(unsent()).toBe(0)
    type('chữ khác', screen.getByRole('textbox', { name: 'Sửa bình luận' }))
    expect(unsent()).toBe(1)
  })
})

describe('Comments for a moderator', () => {
  const removal = vi.mocked(moderationService.removeComment)
  const mine = comment('c2', { author: someone('toi', 'Tôi'), createdAt: at(2) })
  const other = comment('c1', { createdAt: at(1), replyCount: 2 })
  beforeEach(() => {
    vi.resetAllMocks()
    service.list.mockResolvedValue(page([mine, other]))
  })
  afterEach(cleanup)

  async function as(role: string, owner = 'chu') {
    open(post({ author: someone(owner, 'Chủ'), commentCount: 4 }), { role })
    await screen.findByText('chữ c1')
  }
  const items = (id: string) => {
    fireEvent.click(card(id).getByRole('button', { name: 'Tuỳ chọn bình luận' }))
    return ['Chỉnh sửa', 'Xoá', 'Gỡ vì vi phạm'].filter((name) =>
      card(id).queryByRole('button', { name }),
    )
  }

  it('a user has no menu on the comment of somebody else', async () => {
    await as('USER')
    expect(card('c1').queryByRole('button', { name: 'Tuỳ chọn bình luận' })).toBeNull()
  })

  it.each(['MODERATOR', 'ADMIN', 'SUPER_ADMIN'])('%s gets one item on each', async (role) => {
    await as(role)
    expect(items('c1')).toEqual(['Gỡ vì vi phạm'])
    expect(items('c2')).toEqual(['Chỉnh sửa', 'Xoá'])
  })

  it('on their own post a moderator removes others the moderator way', async () => {
    await as('MODERATOR', 'toi')
    expect(items('c1')).toEqual(['Gỡ vì vi phạm'])
  })

  it('asks with the number of replies, removes, and the numbers fall', async () => {
    removal.mockResolvedValue()
    await as('MODERATOR', 'toi')
    menu('c1', 'Gỡ vì vi phạm')
    expect(screen.getByRole('dialog', { name: 'Gỡ bình luận này và 2 câu trả lời?' })).toBeTruthy()
    expect(removal).not.toHaveBeenCalled()

    press('Gỡ')

    await waitFor(() => expect(texts()).toEqual(['chữ c2']))
    expect(removal).toHaveBeenCalledWith('c1')
    expect(service.remove).not.toHaveBeenCalled()
    expect(shown.commentCount).toBe(1)
  })

  it.each([
    [403, 'Bạn không còn quyền gỡ nội dung'],
    [503, 'Chưa gỡ được. Vui lòng thử lại.'],
  ])('on %i says so and keeps the comment', async (status, message) => {
    removal.mockRejectedValue({ status })
    await as('MODERATOR')
    menu('c1', 'Gỡ vì vi phạm')
    press('Gỡ')

    expect((await screen.findByRole('alert')).textContent).toContain(message)
    expect(texts()).toContain('chữ c1')
    expect(shown.commentCount).toBe(4)
  })

  it('a post gone meanwhile is told to the parent', async () => {
    removal.mockRejectedValue({ status: 404, code: 'POST_UNAVAILABLE' })
    await as('MODERATOR')
    menu('c1', 'Gỡ vì vi phạm')
    press('Gỡ')

    await waitFor(() => expect(gone).toHaveBeenCalled())
  })
})
