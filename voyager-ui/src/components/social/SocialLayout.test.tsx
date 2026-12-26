import { cleanup, render, screen } from '@testing-library/react'
import { createMemoryRouter, matchRoutes, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SocialLayout } from '@/components/social/SocialLayout'
import { useAuth } from '@/hooks/useAuth'
import { router } from '@/routes/router'
import { userService } from '@/services/userService'

vi.mock('@/hooks/useAuth', () => ({ useAuth: vi.fn() }))
vi.mock('@/services/userService', () => ({ userService: { getMe: vi.fn() } }))
vi.mock('@/components/social/FeedContacts', () => ({ FeedContacts: () => <p>bạn bè</p> }))
vi.mock('@/components/social/TrendingTags', () => ({ TrendingTags: () => <p>thịnh hành</p> }))

/** Cột bên của một đường dẫn lấy đúng theo bảng đường dẫn thật (`handle`), trang thay bằng chữ. */
function open(path: string, user: unknown = { profile: { sub: 'me', name: 'An' } }) {
  vi.mocked(useAuth).mockReturnValue({ user, loading: false } as ReturnType<typeof useAuth>)
  const matches = matchRoutes(router.routes, path)!
  const from = matches.findIndex((it) => it.route.element && isFrame(it.route.element))
  expect(from, `${path} nằm trong khung`).toBeGreaterThanOrEqual(0)
  const handle = Object.assign({}, ...matches.map((it) => it.route.handle))
  const memory = createMemoryRouter(
    [{ element: <SocialLayout />, children: [{ path: '*', element: <p>nội dung</p>, handle }] }],
    { initialEntries: [path] },
  )
  render(<RouterProvider router={memory} />)
  return memory
}
const isFrame = (element: unknown) => (element as { type?: unknown }).type === SocialLayout
const menu = () => screen.queryByRole('navigation', { name: 'Lối tắt' })

describe('SocialLayout', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(userService.getMe).mockResolvedValue({ username: 'an.nguyen' } as never)
  })
  afterEach(cleanup)

  it.each([
    '/',
    '/notifications',
    '/hashtag/bien',
    '/posts/1',
    '/preferences',
    '/profile',
    '/activity',
    '/ai-consent',
  ])('has the menu, then the content, then trending above the friends at %s', (path) => {
    open(path)

    const order = [
      menu()!,
      ...['nội dung', 'thịnh hành', 'bạn bè'].map((it) => screen.getByText(it)),
    ]
    order.slice(1).forEach((next, i) => {
      expect(order[i].compareDocumentPosition(next) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    })
  })

  it.each(['/u/an', '/u/an/friends', '/admin/users'])(
    'has the menu but no right column at %s',
    (path) => {
      open(path)

      expect(menu()).toBeTruthy()
      expect(screen.queryByText('bạn bè')).toBeNull()
    },
  )

  it('leaves the left side to the menu of the search page', () => {
    open('/search')

    expect(menu()).toBeNull()
    expect(screen.getByText('bạn bè')).toBeTruthy()
  })

  it.each(['/friends', '/friends/blocked', '/messages', '/messages/1'])(
    'adds no column at %s, which has its own menu',
    (path) => {
      open(path)

      expect(menu()).toBeNull()
      expect(screen.queryByText('bạn bè')).toBeNull()
    },
  )

  it('adds nothing for a visitor, and is not around the page that does not exist', () => {
    open('/', null)

    expect(menu()).toBeNull()
    expect(userService.getMe).not.toHaveBeenCalled()
    expect(
      matchRoutes(router.routes, '/khong-co')!.some(
        (it) => it.route.element && isFrame(it.route.element),
      ),
    ).toBe(false)
  })

  it('links to what exists, marks the open page and keeps the columns between pages', async () => {
    const memory = open('/notifications')
    const links = () => [...menu()!.querySelectorAll('a')]

    await vi.waitFor(() =>
      expect(links().map((it) => it.getAttribute('href'))).toEqual([
        '/u/an.nguyen',
        '/friends',
        '/messages',
        '/notifications',
        '/people',
        '/preferences',
      ]),
    )
    const marked = () => screen.queryAllByRole('link', { current: 'page' }).map((it) => it.title)
    expect(marked()).toEqual(['Thông báo'])
    const before = menu()

    await memory.navigate('/preferences')

    await vi.waitFor(() => expect(marked()).toEqual(['Sở thích']))
    expect(menu()).toBe(before)
    expect(userService.getMe).toHaveBeenCalledOnce()
  })
})
