import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { useState, type ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Comments } from '@/components/post/Comments'
import { PostCard } from '@/components/post/PostCard'
import { PostComposer } from '@/components/post/PostComposer'
import { comment, post, someone } from '@/components/post/testComments'
import { AuthContext } from '@/contexts/authContext'
import { commentService } from '@/services/commentService'
import { postService } from '@/services/postService'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn(), people: vi.fn() },
}))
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
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/components/post/ReactionButton', () => ({ ReactionButton: () => null }))
vi.mock('@/components/post/ReactionSummary', () => ({ ReactionSummary: () => null }))

const posts = vi.mocked(postService)
const comments = vi.mocked(commentService)
const bo = someone('bo', 'Lê Thị Bơ')
const dung = someone('dung', 'Đỗ Dũng')
const eve = someone('eve', 'Bài Viên')

const signedIn = (children: ReactNode) =>
  render(
    <AuthContext
      value={{ user: { profile: { sub: 'me' } } as never, loading: false, refresh: async () => {} }}
    >
      <MemoryRouter>{children}</MemoryRouter>
    </AuthContext>,
  )
const settle = () => act(async () => {})

const field = (name: RegExp = /Nội dung|Viết|Sửa/) =>
  screen.getByRole<HTMLTextAreaElement>('textbox', { name })
/** Gõ thêm vào cuối, con trỏ ở cuối. */
const add = async (words: string, box = field()) => {
  fireEvent.change(box, { target: { value: box.value + words } })
  await settle()
}
/** Tên và @username của từng dòng, không tính chữ cái ở ảnh đại diện. */
const options = () => screen.queryAllByRole('option').map((it) => it.lastElementChild!.textContent)
const key = (name: string) => fireEvent.keyDown(field(), { key: name })
const choose = async (name: string) => {
  fireEvent.click(screen.getByRole('option', { name: new RegExp(name) }))
  await settle()
}
const submit = async (name: string) => {
  fireEvent.click(screen.getByRole('button', { name }))
  await settle()
}

const onSaved = vi.fn()
async function compose(edited?: Post) {
  const view = signedIn(<PostComposer post={edited} onClose={vi.fn()} onSaved={onSaved} />)
  await settle()
  return view
}

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(userService.getMe).mockResolvedValue({
    displayName: 'Minh Anh',
    avatar: { url512: null, url128: null },
    visibility: 'MEMBERS',
  } as never)
  vi.mocked(socialService.getConnections).mockResolvedValue({
    items: [bo, dung] as never,
    total: 2,
  } as never)
  comments.list.mockResolvedValue({ items: [], nextCursor: null })
  comments.replies.mockResolvedValue({ items: [], nextCursor: null })
  posts.people.mockResolvedValue([])
  posts.create.mockImplementation(async (body) => post({ text: body.text }))
  posts.update.mockImplementation(async (_, body) => post({ text: body.text, version: 2 }))
})
afterEach(cleanup)

describe('text with links', () => {
  const people = [
    { number: 1, person: bo },
    { number: 2, person: null },
  ]
  const href = (name: string) => screen.queryByRole('link', { name })?.getAttribute('href')

  it('links hashtags and present names in a post', () => {
    const shown = post({ text: '#ĐàNẵng cùng @[1], @[2], @[3] và a#không', mentions: people })
    signedIn(<PostCard post={shown} onChange={vi.fn()} onRemove={vi.fn()} />)

    expect(href('#ĐàNẵng')).toBe(`/hashtag/${encodeURIComponent('ĐàNẵng')}`)
    expect(href('Lê Thị Bơ')).toBe('/u/bo')
    expect(screen.getByText('Người dùng Voyager').closest('a')).toBeNull()
    expect(screen.queryByRole('link', { name: /#không/ })).toBeNull()
    expect(screen.getByRole('article').textContent).toContain(
      '#ĐàNẵng cùng Lê Thị Bơ, Người dùng Voyager, @[3] và a#không',
    )
  })

  it('shows names in comments, where # stays text', async () => {
    comments.list.mockResolvedValue({
      items: [comment('c1', { text: '#biển với @[1]', mentions: [people[0]] })],
      nextCursor: null,
    })
    signedIn(<Comments post={post()} onChange={vi.fn()} onGone={vi.fn()} />)

    expect(await screen.findByRole('link', { name: 'Lê Thị Bơ' })).toBeTruthy()
    expect(screen.queryByRole('link', { name: '#biển' })).toBeNull()
    expect(document.querySelector('[data-comment-text]')!.textContent).toBe('#biển với Lê Thị Bơ')
  })

  it('does not cut a hashtag or a mention in half when folding a long post', () => {
    const shown = post({ text: `${'a '.repeat(198)}#biểnxanh và ${'b '.repeat(50)}` })
    signedIn(<PostCard post={shown} onChange={vi.fn()} onRemove={vi.fn()} />)

    expect(href('#biểnxanh')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Xem thêm' })).toBeTruthy()
  })
})

describe('choosing who to mention', () => {
  it('lists friends by name or @username without diacritics and sends the number', async () => {
    await compose()
    await add('Đi với @')
    expect(options()).toEqual(['Lê Thị Bơ@bo', 'Đỗ Dũng@dung'])
    await add('thi bo')
    expect(options()).toEqual(['Lê Thị Bơ@bo'])

    await choose('Bơ')
    expect(field().value).toBe('Đi với Lê Thị Bơ ')
    expect(screen.queryByRole('listbox')).toBeNull()
    await submit('Đăng')

    expect(posts.create.mock.calls[0][0]).toMatchObject({
      text: 'Đi với @[1] ',
      mentions: [{ number: 1, userId: 'bo' }],
    })
    // Máy chủ trả đúng chữ đã gửi: không sửa thêm lần nào.
    expect(posts.update).not.toHaveBeenCalled()
    expect(posts.people).not.toHaveBeenCalled()
  })

  it.each(['Enter', 'Tab'])('chooses with the arrows and %s', async (how) => {
    await compose()
    await add('@')
    key('ArrowDown')
    expect(screen.getByRole('option', { selected: true }).textContent).toContain('Đỗ Dũng')
    expect(field().getAttribute('aria-activedescendant')).toBe(
      screen.getByRole('option', { selected: true }).id,
    )
    expect(key(how)).toBe(false)
    expect(field().value).toBe('Đỗ Dũng ')
  })

  it('closes on Escape without closing the dialog, and stays closed for that @', async () => {
    await compose()
    await add('@d')
    expect(key('Escape')).toBe(false)
    expect(screen.queryByRole('listbox')).toBeNull()
    await add('u')
    expect(screen.queryByRole('listbox')).toBeNull()
    expect(field().value).toBe('@du')
    await add(' @')
    expect(screen.getByRole('listbox')).toBeTruthy()
  })

  it('leaves the keys alone when no name matches', async () => {
    await compose()
    await add('@zz')
    expect(screen.queryByRole('listbox')).toBeNull()
    expect(key('Enter')).toBe(true)
  })

  it('sends plain text after a part of the name is deleted', async () => {
    await compose()
    await add('@')
    await choose('Dũng')
    fireEvent.change(field(), { target: { value: 'Đỗ Dũn ' } })
    await submit('Đăng')

    expect(posts.create.mock.calls[0][0].text).toBe('Đỗ Dũn ')
    expect(posts.create.mock.calls[0][0].mentions).toBeUndefined()
  })

  it('also lists the people of the post being edited, never myself', async () => {
    posts.people.mockResolvedValue([eve, someone('me', 'Minh Anh'), bo])
    await compose(post({ text: 'chào ' }))
    await add('@')

    await waitFor(() => expect(options()).toHaveLength(3))
    expect(options()).toEqual(['Bài Viên@eve', 'Lê Thị Bơ@bo', 'Đỗ Dũng@dung'])
    expect(posts.people).toHaveBeenCalledWith('p1', '')
  })

  it('shows present names when editing, keeps numbers and sends only new people', async () => {
    await compose(
      post({
        text: '@[3] và @[5] ',
        mentions: [
          { number: 3, person: bo },
          { number: 5, person: null },
        ],
      }),
    )
    expect(field().value).toBe('Lê Thị Bơ và Người dùng Voyager ')
    await add('@dung')
    await choose('Dũng')
    await submit('Lưu')

    expect(posts.update.mock.calls[0][1]).toMatchObject({
      text: '@[3] và @[5] @[6] ',
      mentions: [{ number: 6, userId: 'dung' }],
    })
  })

  it('brings a saved post up to date when another person was chosen before resending', async () => {
    // Lần đầu đã lưu với Bơ nhưng mất câu trả lời; đổi sang Dũng thì số trùng, người khác.
    posts.create.mockRejectedValueOnce({ status: 0 })
    posts.create.mockResolvedValue(post({ text: '@[1] ', mentions: [{ number: 1, person: bo }] }))
    await compose()
    await add('@')
    await choose('Bơ')
    await submit('Đăng')
    fireEvent.change(field(), { target: { value: '' } })
    await add('@')
    await choose('Dũng')
    await submit('Đăng')

    expect(posts.update.mock.calls[0][1]).toMatchObject({
      text: '@[2] ',
      mentions: [{ number: 2, userId: 'dung' }],
    })
  })

  it('does not edit a post in which the server turned a mention into plain text', async () => {
    posts.create.mockResolvedValue(post({ text: 'Lê Thị Bơ ' }))
    await compose()
    await add('@')
    await choose('Bơ')
    await submit('Đăng')

    expect(onSaved).toHaveBeenCalled()
    expect(posts.update).not.toHaveBeenCalled()
  })

  it('refuses 31 hashtags before sending and keeps the text', async () => {
    await compose()
    const text = Array.from({ length: 31 }, (_, i) => `#th${i}`).join(' ')
    await add(text)

    expect(screen.getByText('Dùng tối đa 30 hashtag.')).toBeTruthy()
    await submit('Đăng')
    expect(posts.create).not.toHaveBeenCalled()
    expect(field().value).toBe(text)
  })

  it('counts a mention as one character', async () => {
    await compose()
    await add(`${'a'.repeat(4998)} @`)
    await choose('Bơ')
    fireEvent.change(field(), { target: { value: field().value.trimEnd() } })

    expect(screen.getByText('Còn 0 ký tự')).toBeTruthy()
    await submit('Đăng')
    expect(posts.create).toHaveBeenCalled()
  })
})

describe('mentions in comments', () => {
  function Thread() {
    const [value, setValue] = useState(post({ commentCount: 2 }))
    return <Comments post={value} onChange={setValue} onGone={vi.fn()} />
  }
  const root = comment('c1', { author: dung, replyCount: 1 })
  const reply = comment('c2', { author: bo, rootId: 'c1' })
  async function open() {
    comments.list.mockResolvedValue({ items: [root], nextCursor: null })
    comments.replies.mockResolvedValue({ items: [reply], nextCursor: null })
    comments.create.mockResolvedValue(comment('c3', { rootId: 'c1' }))
    signedIn(<Thread />)
    fireEvent.click(await screen.findByRole('button', { name: 'Xem 1 câu trả lời' }))
    await settle()
  }
  const answer = (id: string) =>
    fireEvent.click(
      within(document.querySelector<HTMLElement>(`[data-comment="${id}"]`)!).getByRole('button', {
        name: 'Trả lời',
      }),
    )
  const box = () => field(/Viết/)

  it('asks the people of the post and sends with Enter after the list is closed', async () => {
    posts.people.mockResolvedValue([eve])
    await open()
    await add('@vien', box())
    await waitFor(() => expect(options()).toEqual(['Bài Viên@eve']))

    fireEvent.keyDown(box(), { key: 'Enter' })
    expect(comments.create).not.toHaveBeenCalled()
    expect(box().value).toBe('Bài Viên ')
    fireEvent.keyDown(box(), { key: 'Enter' })
    await settle()

    expect(comments.create.mock.calls[0][1]).toMatchObject({
      text: '@[1] ',
      mentions: [{ number: 1, userId: 'eve' }],
    })
  })

  it('puts the name in front when answering a reply, not when answering a comment', async () => {
    await open()
    answer('c1')
    expect(box().value).toBe('')

    answer('c2')
    expect(box().value).toBe('Lê Thị Bơ ')
    fireEvent.click(screen.getByRole('button', { name: 'Bỏ trả lời' }))
    expect(box().value).toBe('')

    answer('c2')
    await add('đúng rồi', box())
    fireEvent.click(screen.getByRole('button', { name: 'Gửi bình luận' }))
    await settle()
    expect(comments.create.mock.calls[0][1]).toMatchObject({
      text: '@[1] đúng rồi',
      replyToId: 'c2',
      mentions: [{ number: 1, userId: 'bo' }],
    })
    expect(box().value).toBe('')
  })

  it('lets the name be taken away', async () => {
    await open()
    answer('c2')
    fireEvent.change(box(), { target: { value: 'ừ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Gửi bình luận' }))
    await settle()

    expect(comments.create.mock.calls[0][1].text).toBe('ừ')
    expect(comments.create.mock.calls[0][1].mentions).toBeUndefined()
  })

  it('edits a comment with names, sending only new people', async () => {
    const mine = comment('c1', {
      author: someone('me', 'Minh Anh'),
      text: '@[1] ',
      mentions: [{ number: 1, person: bo }],
    })
    comments.list.mockResolvedValue({ items: [mine], nextCursor: null })
    comments.update.mockResolvedValue(mine)
    signedIn(<Comments post={post()} onChange={vi.fn()} onGone={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Tuỳ chọn bình luận' }))
    fireEvent.click(screen.getByRole('button', { name: 'Chỉnh sửa' }))
    const edit = field(/Sửa/)
    expect(edit.value).toBe('Lê Thị Bơ ')
    await add('@dung', edit)
    fireEvent.click(screen.getByRole('option', { name: /Dũng/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Lưu' }))
    await settle()

    expect(comments.update.mock.calls[0][1]).toMatchObject({
      text: '@[1] @[2] ',
      mentions: [{ number: 2, userId: 'dung' }],
    })
  })
})
