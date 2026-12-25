import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { useState } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ShareButton } from '@/components/post/ShareButton'
import { testPost } from '@/components/post/testPost'
import { AuthContext } from '@/contexts/authContext'
import { messageService } from '@/services/messageService'
import { postService } from '@/services/postService'
import { socialService } from '@/services/socialService'
import { userService } from '@/services/userService'
import type { Post } from '@/types/post'

vi.mock('@/components/post/PostMedia', () => ({ PostMedia: () => <img alt="ảnh của bài gốc" /> }))
vi.mock('@/services/postService', () => ({
  postService: { create: vi.fn(), get: vi.fn(), update: vi.fn() },
}))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/services/socialService', () => ({ socialService: { getConnections: vi.fn() } }))
vi.mock('@/services/messageService', () => ({
  messageService: { getConversations: vi.fn(), openDirect: vi.fn(), sharePost: vi.fn() },
}))
const posts = vi.mocked(postService)
const chats = vi.mocked(messageService)
const social = vi.mocked(socialService)

const changed = vi.fn()
const onRemove = vi.fn()
const person = (userId: string, displayName: string) => ({
  userId,
  username: userId,
  displayName,
  avatar: { url512: null, url128: null },
})
const original = testPost({ id: 'goc', author: person('an', 'An'), text: 'Bài của An' })
const shared = (inside: Post | null) =>
  testPost({ id: 'chia', sharedPost: { available: !!inside, post: inside } })

function Card({ first }: { first: Post }) {
  const [post, setPost] = useState(first)
  return (
    <ShareButton
      post={post}
      onChange={(update) => {
        changed(update(post))
        setPost(update)
      }}
      onRemove={onRemove}
    />
  )
}
const show = (post: Post, me = 'me') =>
  render(
    <AuthContext
      value={{ user: { profile: { sub: me } } as never, loading: false, refresh: async () => {} }}
    >
      <MemoryRouter>
        <Card first={post} />
      </MemoryRouter>
    </AuthContext>,
  )
const settle = () => act(async () => {})
const click = async (name: string | RegExp) => {
  fireEvent.click(screen.getByRole('button', { name }))
  await settle()
}
const openBox = () => click(/^Chia sẻ/)
const toPage = async () => {
  await openBox()
  await click('Chia sẻ lên trang của bạn')
}
const toChat = async () => {
  await openBox()
  await click('Gửi trong tin nhắn')
}

const direct = (id: string, userId: string, name: string) => ({
  id,
  kind: 'DIRECT' as const,
  name: null,
  peer: person(userId, name),
  faces: [],
  lastMessage: {} as never,
  unread: false,
  muted: false,
})
const group = { ...direct('g1', 'x', 'x'), kind: 'GROUP' as const, name: 'Đà Nẵng', peer: null }
const friend = (userId: string, displayName: string) => ({
  ...person(userId, displayName),
  relationship: 'FRIENDS',
})
const row = (name: string) => screen.getByText(name).closest('li')!
const send = async (name: string) => {
  fireEvent.click(within(row(name)).getByRole('button', { name: /^(Gửi|Thử lại)/ }))
  await settle()
}

beforeEach(() => {
  vi.resetAllMocks()
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true
  }
  HTMLDialogElement.prototype.close = function () {
    this.open = false
  }
  vi.mocked(userService.getMe).mockResolvedValue({
    displayName: 'Minh Anh',
    visibility: 'MEMBERS',
    avatar: { url512: null, url128: null },
  } as never)
  chats.getConversations.mockResolvedValue({
    items: [direct('c1', 'binh', 'Bình'), group],
    people: [],
    nextCursor: null,
  })
  social.getConnections.mockResolvedValue({
    items: [friend('binh', 'Bình'), friend('chi', 'Chi')],
    total: 2,
  } as never)
  chats.openDirect.mockResolvedValue({ id: 'c-chi' } as never)
  chats.sharePost.mockResolvedValue()
  posts.create.mockImplementation(async (body) =>
    testPost({ id: 'moi', text: body.text, visibility: body.visibility }),
  )
})
afterEach(cleanup)

describe('ShareButton', () => {
  it('shows the number of shares, also on my private post, and nothing when read only', () => {
    show(testPost({ visibility: 'ONLY_ME', shareCount: 3 }))
    expect(screen.getByRole('button', { name: /^Chia sẻ/ }).textContent).toContain('3')
    cleanup()
    show(testPost({ readOnly: true }))
    expect(screen.queryByRole('button')).toBeNull()
  })

  it.each([
    ['PUBLIC', 'an', 'Bài gốc: ai đã đăng nhập cũng xem được'],
    [
      'FRIENDS',
      'an',
      'Chỉ bạn bè của An xem được bài gốc, người khác sẽ thấy câu Bài viết không còn xem được',
    ],
    ['ONLY_ME', 'me', 'Chỉ mình bạn xem được bài gốc'],
  ] as const)('says who can see a %s original', async (visibility, author, words) => {
    show(testPost({ visibility, author: person(author, 'An') }))
    await openBox()
    expect(screen.getByText(words)).toBeTruthy()
  })

  it('speaks of the original, not of the post that shares it', async () => {
    show(shared({ ...original, visibility: 'FRIENDS' }))
    await openBox()
    expect(screen.getByText(/^Chỉ bạn bè của An/)).toBeTruthy()
  })

  it('only says that the original is gone when I cannot see it', async () => {
    show(shared(null))
    await openBox()
    expect(screen.getByText('Bài viết không còn xem được')).toBeTruthy()
    expect(screen.queryByRole('button', { name: /trang của bạn|tin nhắn/ })).toBeNull()
    expect(posts.create).not.toHaveBeenCalled()
  })

  it('posts the original to my page without any words, and counts it', async () => {
    show(testPost({ shareCount: 1 }))
    await toPage()
    expect(screen.getByRole('dialog', { name: 'Chia sẻ bài viết' })).toBeTruthy()
    expect(screen.getByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    await click('Đăng')
    expect(posts.create).toHaveBeenCalledWith({
      clientPostId: expect.any(String),
      text: '',
      visibility: 'PUBLIC',
      sharedPostId: 'p1',
    })
    expect(changed.mock.lastCall![0].shareCount).toBe(2)
    expect(screen.queryByRole('dialog')).toBeNull()
    const link = screen.getByRole('link', { name: 'Xem bài' })
    expect(link.getAttribute('href')).toBe('/posts/moi')
  })

  it('points a share of a share at the original', async () => {
    show(shared(original))
    await toPage()
    await click('Đăng')
    expect(posts.create.mock.calls[0][0].sharedPostId).toBe('goc')
  })

  it('tells that a post is gone when sharing it, then removes it', async () => {
    vi.useFakeTimers()
    posts.create.mockRejectedValue({ status: 404 })
    show(testPost())
    await toPage()
    await click('Đăng')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByRole('status').textContent).toContain('Bài viết không còn xem được')
    expect(onRemove).not.toHaveBeenCalled()
    await act(() => vi.advanceTimersByTimeAsync(6_000))
    expect(onRemove).toHaveBeenCalledTimes(1)
    vi.useRealTimers()
  })

  it('keeps a share whose original has just gone, and hides the original', async () => {
    posts.create.mockRejectedValue({ status: 404 })
    show(shared(original))
    await toPage()
    await click('Đăng')
    expect(changed.mock.lastCall![0].sharedPost).toEqual({ available: false, post: null })
    expect(onRemove).not.toHaveBeenCalled()
  })
})

describe('sending a post in a message', () => {
  it('lists conversations and friends once each, and searches them without marks', async () => {
    show(testPost())
    await toChat()
    expect(screen.getAllByRole('listitem').map((it) => it.textContent)).toHaveLength(3)
    fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'da nang' } })
    expect(screen.getAllByRole('listitem')).toHaveLength(1)
    expect(screen.getByText('Đà Nẵng')).toBeTruthy()
  })

  it('reads every page of conversations', async () => {
    chats.getConversations
      .mockResolvedValueOnce({ items: [direct('c1', 'binh', 'Bình')], people: [], nextCursor: '2' })
      .mockResolvedValueOnce({ items: [group], people: [], nextCursor: null })
    show(testPost())
    await toChat()
    expect(chats.getConversations).toHaveBeenLastCalledWith('2')
    expect(screen.getByText('Đà Nẵng')).toBeTruthy()
  })

  it('sends to several one after another with the common message, the original for a share', async () => {
    show(shared(original))
    await toChat()
    fireEvent.change(screen.getByRole('textbox', { name: 'Lời nhắn' }), {
      target: { value: 'xem nhé' },
    })
    await send('Bình')
    await send('Chi')
    expect(chats.openDirect).toHaveBeenCalledTimes(1)
    expect(chats.openDirect).toHaveBeenCalledWith('chi')
    expect(chats.sharePost.mock.calls).toEqual([
      ['c1', expect.any(String), 'xem nhé', 'goc'],
      ['c-chi', expect.any(String), 'xem nhé', 'goc'],
    ])
    expect(within(row('Bình')).getByText('Đã gửi')).toBeTruthy()
    expect(within(row('Bình')).queryByRole('button')).toBeNull()
  })

  it('does not send twice on a double click', async () => {
    chats.sharePost.mockReturnValue(new Promise(() => {}))
    show(testPost())
    await toChat()
    await send('Bình')
    fireEvent.click(within(row('Bình')).getByRole('button'))
    expect(chats.sharePost).toHaveBeenCalledTimes(1)
  })

  it('tries again with the same message id after a lost connection', async () => {
    chats.sharePost.mockRejectedValueOnce({ status: 0 })
    show(testPost())
    await toChat()
    await send('Bình')
    expect(within(row('Bình')).getByRole('alert').textContent).toBe('Chưa gửi được.')
    await send('Bình')
    const [first, second] = chats.sharePost.mock.calls
    expect(second[1]).toBe(first[1])
    expect(within(row('Bình')).getByText('Đã gửi')).toBeTruthy()
  })

  it('says on its row that I may not message there', async () => {
    chats.sharePost.mockRejectedValue({ status: 403, code: 'NOT_MESSAGEABLE' })
    show(testPost())
    await toChat()
    await send('Đà Nẵng')
    expect(within(row('Đà Nẵng')).getByRole('alert').textContent).toBe(
      'Bạn không thể gửi tin nhắn trong cuộc trò chuyện này.',
    )
    expect(within(row('Đà Nẵng')).queryByRole('button')).toBeNull()
  })

  it('closes and removes a post that cannot be seen any more', async () => {
    chats.sharePost.mockRejectedValue({ status: 404, code: 'POST_UNAVAILABLE' })
    show(testPost())
    await toChat()
    await send('Bình')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByRole('status').textContent).toContain('Bài viết không còn xem được')
  })
})
