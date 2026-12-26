import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SharedPostBox } from '@/components/post/SharedPostBox'
import { testPost } from '@/components/post/testPost'

vi.mock('@/components/post/PostMedia', () => ({ PostMedia: () => <img alt="ảnh của bài gốc" /> }))

afterEach(cleanup)

describe('SharedPostBox', () => {
  it('shows the original with its person, level, text and pictures, which open its page', () => {
    const post = testPost({
      id: 'goc',
      visibility: 'FRIENDS',
      attachments: [{ id: 'f', kind: 'IMAGE' } as never],
    })
    render(
      <MemoryRouter>
        <SharedPostBox shared={{ available: true, post }} />
      </MemoryRouter>,
    )
    expect(screen.getByRole('link', { name: 'Minh Anh' }).getAttribute('href')).toBe('/u/minhanh')
    expect(screen.getByText('Bạn bè')).toBeTruthy()
    expect(screen.getByText('Sáng nay lên Sơn Trà.')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Xem bài gốc' }).getAttribute('href')).toBe(
      '/posts/goc',
    )
    expect(screen.getByRole('img', { name: 'ảnh của bài gốc' })).toBeTruthy()
  })

  it('shows the names of the people the original mentions', () => {
    const { author } = testPost()
    const post = testPost({
      text: 'Đi cùng @[1] và @[2]',
      mentions: [{ number: 1, person: author }],
    })
    render(
      <MemoryRouter>
        <SharedPostBox shared={{ available: true, post }} />
      </MemoryRouter>,
    )
    expect(screen.getAllByRole('link', { name: 'Minh Anh' })).toHaveLength(2)
    expect(screen.getByText(/và @\[2\]/)).toBeTruthy()
  })

  it('says only one sentence when I cannot see the original', () => {
    const { container } = render(<SharedPostBox shared={{ available: false, post: null }} />)
    expect(container.textContent).toBe('Bài viết không còn xem được')
  })
})
