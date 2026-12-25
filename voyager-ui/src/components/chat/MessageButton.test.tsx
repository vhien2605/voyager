import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { Link, MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MessageButton } from '@/components/chat/MessageButton'
import { messageService } from '@/services/messageService'

vi.mock('@/services/messageService', () => ({ messageService: { openDirect: vi.fn() } }))
const service = vi.mocked(messageService)

const open = () =>
  render(
    <MemoryRouter initialEntries={['/u/binh']}>
      <Routes>
        <Route path="/u/:username" element={<MessageButton userId="u2" name="Bình" named />} />
        <Route path="/messages/:conversationId" element={<p>Khung chat</p>} />
      </Routes>
    </MemoryRouter>,
  )
const press = () => fireEvent.click(screen.getByRole('button', { name: 'Nhắn tin Bình' }))

describe('MessageButton', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('is busy while opening, then goes to the conversation', async () => {
    let answer!: (value: never) => void
    service.openDirect.mockImplementation(() => new Promise((resolve) => (answer = resolve)))
    open()

    press()
    press()

    const button = screen.getByRole('button', { name: 'Nhắn tin Bình' })
    expect(button.getAttribute('aria-disabled')).toBe('true')
    expect(service.openDirect.mock.calls).toEqual([['u2']])
    answer({ id: 'c1' } as never)
    expect(await screen.findByText('Khung chat')).toBeTruthy()
  })

  function Where() {
    return <p data-testid="path">{useLocation().pathname}</p>
  }

  it.each([
    ['is gone from the page', false],
    ['stays while the path changes', true],
  ])('does not pull the user back when the button %s', async (_, stays) => {
    let answer!: (value: never) => void
    service.openDirect.mockImplementation(() => new Promise((resolve) => (answer = resolve)))
    const button = <MessageButton userId="u2" name="Bình" named />
    render(
      <MemoryRouter initialEntries={['/u/binh']}>
        <Where />
        <Link to="/friends">đi nơi khác</Link>
        {stays && button}
        <Routes>
          <Route path="/u/:username" element={stays ? null : button} />
          <Route path="*" element={null} />
        </Routes>
      </MemoryRouter>,
    )
    press()
    fireEvent.click(screen.getByRole('link', { name: 'đi nơi khác' }))

    await act(async () => answer({ id: 'c1' } as never))

    expect(screen.getByTestId('path').textContent).toBe('/friends')
  })

  it.each([
    [403, 'Bạn không nhắn tin được với người này.'],
    [503, 'Chưa mở được cuộc trò chuyện. Vui lòng thử lại.'],
    [0, 'Chưa mở được cuộc trò chuyện. Vui lòng thử lại.'],
  ])('says what happened on status %i and can be pressed again', async (status, text) => {
    service.openDirect.mockRejectedValue({ status, message: 'x' })
    open()

    press()

    expect((await screen.findByRole('alert')).textContent).toBe(text)
    press()
    expect(service.openDirect).toHaveBeenCalledTimes(2)
  })
})
