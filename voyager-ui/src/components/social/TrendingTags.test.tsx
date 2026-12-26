import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TrendingTags } from '@/components/social/TrendingTags'
import { searchService } from '@/services/searchService'

vi.mock('@/services/searchService', () => ({ searchService: { trending: vi.fn() } }))
const trending = vi.mocked(searchService.trending)

const open = () =>
  render(
    <MemoryRouter>
      <TrendingTags />
    </MemoryRouter>,
  )

describe('TrendingTags', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('lists each tag with the number of people and links to it', async () => {
    trending.mockResolvedValue([{ tag: 'danang', people: 12 }])
    open()

    const link = await screen.findByRole('link', { name: /#danang/ })
    expect(link.getAttribute('href')).toBe('/hashtag/danang')
    expect(link.textContent).toContain('12 người đang nói tới')
  })

  it.each([
    ['there is no tag', () => trending.mockResolvedValue([])],
    ['it cannot be read', () => trending.mockRejectedValue({ status: 503 })],
  ])('shows nothing when %s', async (_, answer) => {
    answer()
    const { container } = open()
    await Promise.resolve()

    expect(container.textContent).toBe('')
  })
})
