import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ReactionSummary } from '@/components/post/ReactionSummary'
import { reactionService, type ReactionPeoplePage } from '@/services/reactionService'
import type { ReactionKind, Reactions } from '@/types/post'

vi.mock('@/services/reactionService', () => ({ reactionService: { people: vi.fn() } }))
const people = vi.mocked(reactionService.people)

const target = { type: 'post', id: 'p1' } as const
const gone = vi.fn()

const counts = (some: Partial<Reactions['counts']>) => ({
  LIKE: 0,
  LOVE: 0,
  HAHA: 0,
  WOW: 0,
  SAD: 0,
  ANGRY: 0,
  ...some,
})
const many: Reactions = {
  total: 1234,
  counts: counts({ LIKE: 4, LOVE: 1000, WOW: 30, ANGRY: 200 }),
  mine: null,
}
const item = (n: number, kind: ReactionKind = 'LIKE') => ({
  kind,
  person: {
    userId: `u${n}`,
    username: `nguoi${n}`,
    displayName: `Người ${n}`,
    avatar: { url512: null, url128: null },
  },
})
const page = (
  items: ReactionPeoplePage['items'],
  nextCursor: string | null = null,
): ReactionPeoplePage => ({ total: many.total, counts: many.counts, items, nextCursor })

const show = (reactions: Reactions = many) =>
  render(
    <MemoryRouter>
      <ReactionSummary target={target} reactions={reactions} onChange={vi.fn()} onGone={gone} />
    </MemoryRouter>,
  )
const openDialog = () => {
  show()
  fireEvent.click(screen.getByRole('button', { name: /Xem ai đã bày tỏ/ }))
  return screen.getByRole('dialog')
}
const names = () => screen.queryAllByRole('link').map((it) => it.textContent)

describe('ReactionSummary and ReactionPeople', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(() => {
    cleanup()
    window.IntersectionObserver &&
      (window.IntersectionObserver as unknown as { show: () => void }).show()
  })

  it('shows the three most frequent symbols and the total', () => {
    show()

    const button = screen.getByRole('button', {
      name: '1.234 cảm xúc: Yêu thích, Phẫn nộ, Wow. Xem ai đã bày tỏ',
    })
    expect(button.textContent).toBe('❤️😡😮1.234')
  })

  it('shows nothing without reactions', () => {
    const { container } = show({ total: 0, counts: counts({}), mine: null })

    expect(container.innerHTML).toBe('')
  })

  it('lists people with their symbol, a link and tabs with the true numbers', async () => {
    people.mockResolvedValue(page([item(1, 'LOVE'), item(2, 'WOW')]))

    const dialog = openDialog()
    await screen.findByRole('link', { name: 'Người 1' })

    expect(people).toHaveBeenCalledWith(target, undefined, undefined)
    expect(screen.getByRole('link', { name: 'Người 1' }).getAttribute('href')).toBe('/u/nguoi1')
    expect(names()).toEqual(['Người 1', 'Người 2'])
    const tabs = within(screen.getByRole('group', { name: 'Lọc theo cảm xúc' }))
    expect(tabs.getAllByRole('button').map((it) => it.getAttribute('aria-label'))).toEqual([
      'Tất cả: 1.234',
      'Thích: 4',
      'Yêu thích: 1.000',
      'Wow: 30',
      'Phẫn nộ: 200',
    ])
    expect(within(dialog).getAllByRole('listitem')[0].textContent).toContain('❤️')
  })

  it('shows a person without a name as "Người dùng Voyager", not clickable', async () => {
    const unknown = item(1)
    people.mockResolvedValue(
      page([{ ...unknown, person: { ...unknown.person, username: null, displayName: null } }]),
    )

    openDialog()

    expect(await screen.findByText('Người dùng Voyager')).toBeTruthy()
    expect(screen.queryByRole('link')).toBeNull()
  })

  it('loads more on scrolling, also after an empty page, without repeating anybody', async () => {
    people
      .mockResolvedValueOnce(page([item(1)], 'c1'))
      .mockResolvedValueOnce(page([], 'c2'))
      .mockResolvedValueOnce(page([item(1), item(2)]))

    openDialog()

    await waitFor(() => expect(names()).toEqual(['Người 1', 'Người 2']))
    expect(people.mock.calls.map((it) => it[2])).toEqual([undefined, 'c1', 'c2'])
  })

  it('a tab asks for its kind and drops the late answer of the tab before', async () => {
    let late!: (value: ReactionPeoplePage) => void
    people
      .mockImplementationOnce(() => new Promise((resolve) => (late = resolve)))
      .mockResolvedValueOnce(page([item(2, 'WOW')]))
    openDialog()
    expect(screen.getByText('Đang tải…')).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Wow: 30' }))
    await screen.findByRole('link', { name: 'Người 2' })
    await act(async () => late(page([item(1)])))

    expect(people.mock.calls[1]).toEqual([target, 'WOW', undefined])
    expect(names()).toEqual(['Người 2'])
    expect(screen.getByRole('button', { name: 'Wow: 30' }).getAttribute('aria-pressed')).toBe(
      'true',
    )
  })

  it('says when there is nobody to show', async () => {
    people.mockResolvedValue(page([]))

    openDialog()

    expect(await screen.findByText('Chưa có ai để hiện ở đây.')).toBeTruthy()
  })

  it('offers to try again after an error, keeping who is there', async () => {
    people
      .mockResolvedValueOnce(page([item(1)], 'c1'))
      .mockRejectedValueOnce({ status: 503 })
      .mockResolvedValueOnce(page([item(2)]))
    openDialog()

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa tải được danh sách.')
    expect(names()).toEqual(['Người 1'])
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }))

    await waitFor(() => expect(names()).toEqual(['Người 1', 'Người 2']))
    expect(people.mock.calls[2][2]).toBe('c1')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('closes and reports on 404', async () => {
    people.mockRejectedValue({ status: 404 })

    openDialog()

    await waitFor(() => expect(gone).toHaveBeenCalledTimes(1))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('closes with its button', async () => {
    people.mockResolvedValue(page([item(1)]))
    openDialog()

    fireEvent.click(screen.getByRole('button', { name: 'Đóng' }))

    expect(screen.queryByRole('dialog')).toBeNull()
  })
})
