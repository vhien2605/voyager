import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { createBrowserRouter, Link } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MessagesPage } from '@/pages/Messages/MessagesPage'

vi.mock('@/services/messageService', () => ({
  messageService: {
    getConversation: vi.fn(() => new Promise(() => {})),
    getMessages: vi.fn(() => new Promise(() => {})),
  },
}))
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))

/** Router trình duyệt thật: nút Quay lại dựa vào lịch sử của nó. */
function open(path: string) {
  window.history.replaceState(null, '', path)
  const router = createBrowserRouter([
    { path: '/u/binh', element: <Link to="/messages/c1">vào chat</Link> },
    { path: '/messages/:conversationId', element: <MessagesPage /> },
    { path: '/friends/all', element: <p>Trang bạn bè</p> },
    { path: '/auth/callback', element: <p>Đang đăng nhập</p> },
  ])
  render(<RouterProvider router={router} />)
  return router
}
const back = async () => fireEvent.click(await screen.findByRole('button', { name: 'Quay lại' }))

describe('Quay lại', () => {
  let go: ReturnType<typeof vi.spyOn>
  beforeEach(() => {
    go = vi.spyOn(window.history, 'go')
  })
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it('goes to the friends list when the chat was opened directly', async () => {
    open('/messages/c1')
    await back()
    expect(await screen.findByText('Trang bạn bè')).toBeTruthy()
    expect(go).not.toHaveBeenCalled()
  })

  it('goes to the friends list after the login redirect replaced the page', async () => {
    const router = open('/auth/callback')
    await router.navigate('/messages/c1', { replace: true })

    await back()

    expect(await screen.findByText('Trang bạn bè')).toBeTruthy()
    expect(go).not.toHaveBeenCalled()
  })

  it('goes to the page of the app it came from', async () => {
    open('/u/binh')
    fireEvent.click(screen.getByRole('link', { name: 'vào chat' }))

    await back()

    expect(await screen.findByRole('link', { name: 'vào chat' })).toBeTruthy()
    expect(go).toHaveBeenCalledWith(-1)
  })
})
