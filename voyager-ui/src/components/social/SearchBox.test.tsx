import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, parsePath, useLocation, useNavigate, type InitialEntry } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SearchBox } from '@/components/social/SearchBox'
import { searchPath } from '@/constants/paths'
import { searchService } from '@/services/searchService'

vi.mock('@/services/searchService', () => ({
  searchService: {
    people: vi.fn(),
    hashtags: vi.fn(),
    history: vi.fn(),
    remember: vi.fn(),
    forget: vi.fn(),
    forgetAll: vi.fn(),
  },
}))
const api = vi.mocked(searchService)

const person = (username: string) => ({
  userId: username,
  username,
  displayName: `Tên ${username}`,
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
})
const past = (text: string) => ({ id: `id-${text}`, text, searchedAt: '2026-12-26T00:00:00Z' })

function Place() {
  const { pathname, hash, key } = useLocation()
  const navigate = useNavigate()
  return (
    <>
      <output data-testid="place">{pathname + decodeURIComponent(hash)}</output>
      <span data-testid="key">{key}</span>
      <button onClick={() => void navigate('/u/an')}>away</button>
      <button onClick={() => void navigate(-1)}>back</button>
    </>
  )
}
const open = (path: InitialEntry, before: InitialEntry = '/friends') =>
  render(
    <MemoryRouter initialEntries={[before, path]} initialIndex={1}>
      <SearchBox className="" />
      <Place />
    </MemoryRouter>,
  )
const box = () => screen.getByRole<HTMLInputElement>('combobox')
const focus = () => act(async () => box().focus())
const type = async (value: string) => {
  await focus()
  fireEvent.change(box(), { target: { value } })
}
const wait = (ms: number) => act(async () => void (await vi.advanceTimersByTimeAsync(ms)))
const press = (key: string) => act(async () => void fireEvent.keyDown(box(), { key }))
const enter = () => act(async () => void fireEvent.submit(screen.getByRole('search')))
const place = () => screen.getByTestId('place').textContent
const options = () => screen.queryAllByRole('option').map((it) => it.textContent)

describe('SearchBox', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    api.people.mockResolvedValue({ items: [person('an')], hasNext: false })
    api.hashtags.mockResolvedValue([{ tag: 'danang', people: 4 }])
    api.history.mockResolvedValue([])
    api.remember.mockResolvedValue()
    api.forget.mockResolvedValue()
    api.forgetAll.mockResolvedValue()
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('suggests 5 people and 3 hashtags 300 ms after the last key', async () => {
    open('/')
    await type('a')
    await wait(300)
    await type('da')
    await wait(299)
    expect(api.people).not.toHaveBeenCalled()

    await wait(1)

    expect(api.people.mock.calls).toEqual([['da', 0, 5]])
    expect(api.hashtags.mock.calls).toEqual([['da', 3]])
    expect(screen.getByRole('option', { name: /Tên an/ }).getAttribute('href')).toBe('/u/an')
    expect(screen.getByRole('option', { name: /#danang/ }).getAttribute('href')).toBe(
      '/hashtag/danang',
    )
    expect(box().getAttribute('aria-expanded')).toBe('true')
    expect(place()).toBe('/')
  })

  it('never lets an older answer replace a newer one', async () => {
    let late: (value: never) => void = () => {}
    api.people.mockImplementationOnce(() => new Promise((done) => (late = done)))
    api.people.mockResolvedValue({ items: [person('binh')], hasNext: false })
    open('/')
    await type('an')
    await wait(300)
    await type('binh')
    await wait(300)

    await act(async () => late({ items: [person('an')], hasNext: false } as never))

    expect(screen.getByRole('option', { name: /Tên binh/ })).toBeTruthy()
    expect(screen.queryByRole('option', { name: /Tên an/ })).toBeNull()
  })

  it('opens a suggestion with the arrows and Enter, and closes with Escape', async () => {
    open('/')
    await type('an')
    await wait(300)

    await press('ArrowDown')
    await press('ArrowDown')
    await press('ArrowUp')
    const active = box().getAttribute('aria-activedescendant')!
    expect(document.getElementById(active)!.textContent).toContain('Tên an')
    await press('Escape')
    expect(box().getAttribute('aria-expanded')).toBe('false')
    expect(screen.queryByRole('listbox')).toBeNull()
    expect(box().value).toBe('an')

    await press('ArrowDown')
    await press('ArrowDown')
    await press('Enter')
    expect(place()).toBe('/u/an')
    expect(api.remember).not.toHaveBeenCalled()
  })

  it('opens the results on Enter and remembers the words', async () => {
    open('/')
    await type(' đà lạt ')
    await enter()

    expect(place()).toBe('/search#q=đà+lạt')
    expect(api.remember.mock.calls).toEqual([['đà lạt']])
    expect(box().getAttribute('aria-expanded')).toBe('false')
  })

  it('opens the hashtag tab for words that start with #', async () => {
    open('/')
    await type('#da')
    await wait(300)
    expect(api.hashtags).toHaveBeenCalledWith('da', 3)
    await enter()

    expect(place()).toBe('/search#q=#da&tab=tags')
  })

  it('asks for more instead of searching for a single character', async () => {
    open('/')
    await type('a')
    await enter()

    expect(place()).toBe('/')
    expect(screen.getByText('Gõ ít nhất 2 ký tự để tìm.')).toBeTruthy()
    expect(api.remember).not.toHaveBeenCalled()
  })

  it('shows the last searches when empty, searches one again and removes them', async () => {
    api.history.mockResolvedValue([past('da lat'), past('hue'), past('sapa')])
    open('/')
    await focus()
    const grid = screen.getByRole('grid', { name: 'Tìm kiếm gần đây' })
    expect(within(grid).getAllByRole('row')).toHaveLength(3)

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Xoá hue' })))
    expect(api.forget).toHaveBeenCalledWith('id-hue')
    expect(within(grid).getAllByRole('row')).toHaveLength(2)

    await press('ArrowDown')
    await press('ArrowDown')
    await press('Enter')
    expect(place()).toBe('/search#q=sapa')
    expect(api.remember).toHaveBeenCalledWith('sapa')

    await type('')
    await act(async () => box().blur())
    await focus()
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Xoá tất cả' })))
    expect(api.forgetAll).toHaveBeenCalled()
    expect(screen.queryByRole('grid')).toBeNull()
  })

  it('stays open while Tab moves to its buttons, and closes when focus leaves', async () => {
    api.history.mockResolvedValue([past('hue')])
    open('/')
    await focus()

    await act(async () => screen.getByRole('button', { name: 'Xoá hue' }).focus())
    expect(screen.getByRole('grid')).toBeTruthy()

    await act(async () => screen.getByText('away').focus())
    expect(screen.queryByRole('grid')).toBeNull()
  })

  it('reports a failed part with its own retry, and when to try again', async () => {
    api.people.mockRejectedValueOnce({ status: 429, retryAt: '2026-12-26T03:00:05Z' })
    open('/')
    await type('an')
    await wait(300)

    expect(screen.getByRole('alert').textContent).toMatch(/Thử lại được sau .*:00:05/)
    expect(screen.getByRole('option', { name: /#danang/ })).toBeTruthy()

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Thử lại' })))
    await wait(300)
    expect(screen.getByRole('option', { name: /Tên an/ })).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(api.hashtags).toHaveBeenCalledTimes(1)
  })

  it('follows the address when the user goes back', async () => {
    open(searchPath('an'))
    expect(box().value).toBe('an')

    await act(async () => fireEvent.click(screen.getByText('back')))

    expect(box().value).toBe('')
  })

  it('follows an address changed by hand, which keeps the same key', async () => {
    const typed = (q: string) => ({ ...parsePath(searchPath(q)), key: 'default' })
    open(typed('an'), typed('binh'))

    await act(async () => fireEvent.click(screen.getByText('back')))

    expect(box().value).toBe('binh')
  })

  it('does not pull the user back after they went elsewhere', async () => {
    open('/')
    await type('an')
    await act(async () => fireEvent.click(screen.getByText('away')))

    await wait(300)

    expect(place()).toBe('/u/an')
    expect(options()).toEqual([])
  })

  it('asks again when Enter is pressed on the same words', async () => {
    open(searchPath('an'))
    const before = screen.getByTestId('key').textContent

    await enter()

    expect(place()).toBe('/search#q=an')
    expect(screen.getByTestId('key').textContent).not.toBe(before)
  })
})
