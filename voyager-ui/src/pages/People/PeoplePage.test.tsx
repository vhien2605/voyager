import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { searchPath } from '@/constants/paths'
import { SearchPage } from '@/pages/Search/SearchPage'
import { searchService } from '@/services/searchService'
import { socialService } from '@/services/socialService'

vi.mock('@/services/socialService', () => ({ socialService: { invite: vi.fn() } }))
vi.mock('@/services/searchService', () => ({
  searchService: {
    people: vi.fn(),
    hashtags: vi.fn(),
    posts: vi.fn(),
    trending: vi.fn(),
    history: vi.fn(),
    remember: vi.fn(),
  },
}))

const api = vi.mocked(searchService)
const search = api.people
const person = (username: string) => ({
  userId: username,
  username,
  displayName: `Tên ${username}`,
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
})

function open(q = '') {
  render(
    <MemoryRouter initialEntries={[searchPath(q, 'people')]}>
      <SearchPage />
    </MemoryRouter>,
  )
}
// Từ md trở lên ô tìm nằm trên thanh đầu trang; trong test chỉ có ô của trang.
const box = () => screen.getByRole('combobox')
const enter = (value: string) => {
  fireEvent.change(box(), { target: { value } })
  fireEvent.submit(screen.getByRole('search'))
}
const results = () => within(screen.getByRole('list', { name: 'Kết quả' }))

describe('People tab of the search page', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    api.history.mockResolvedValue([])
    api.remember.mockResolvedValue()
    api.trending.mockResolvedValue([])
    // Enter trong ô tìm mở tab Tất cả: hai phần kia trống để chỉ còn phần người.
    api.hashtags.mockResolvedValue([])
    api.posts.mockResolvedValue({ items: [], nextCursor: null })
  })
  afterEach(cleanup)

  it('explains how to search before anything is typed', () => {
    open()

    expect(screen.getByText('Bạn muốn tìm ai?')).toBeTruthy()
    expect(search).not.toHaveBeenCalled()
  })

  it('searches on Enter and links to each person', async () => {
    search.mockResolvedValue({ items: [person('an')], hasNext: false })
    open('binh')
    await screen.findByRole('list', { name: 'Kết quả' })
    search.mockClear()
    enter('@an')

    await waitFor(() => expect(search.mock.calls).toEqual([['@an', 0, 3]]))
    const link = await screen.findByRole('link', { name: /Tên an/ })
    expect(link.getAttribute('href')).toBe('/u/an')
    expect(screen.queryByText('Bạn muốn tìm ai?')).toBeNull()
  })

  it('adds the next page below', async () => {
    search.mockResolvedValueOnce({ items: [person('an')], hasNext: true })
    search.mockResolvedValueOnce({ items: [person('anh')], hasNext: false })
    open('an')

    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))

    expect(await screen.findByText('@anh')).toBeTruthy()
    expect(screen.getByText('@an')).toBeTruthy()
    expect(search).toHaveBeenLastCalledWith('an', 1)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('ignores an answer that arrives after the words changed', async () => {
    let late: (value: { items: ReturnType<typeof person>[]; hasNext: boolean }) => void = () => {}
    search.mockImplementationOnce(() => new Promise((done) => (late = done)))
    search.mockResolvedValueOnce({ items: [person('binh')], hasNext: false })
    open('an')
    enter('binh')
    expect(await screen.findByText('@binh')).toBeTruthy()

    late({ items: [person('an')], hasNext: false })

    await waitFor(() => expect(screen.queryByText('@an')).toBeNull())
    expect(screen.getByText('@binh')).toBeTruthy()
  })

  it('says so when nobody matches, and still offers help', async () => {
    search.mockResolvedValue({ items: [], hasNext: false })
    open('zz')

    expect(await screen.findByText('Không tìm thấy ai')).toBeTruthy()
  })

  it('invites from the results without leaving them', async () => {
    search.mockResolvedValue({ items: [person('an'), person('binh')], hasNext: false })
    vi.mocked(socialService.invite).mockResolvedValue('OUTGOING')
    open('ten')

    fireEvent.click((await screen.findAllByRole('button', { name: /^Kết bạn/ }))[0])

    expect(await screen.findByRole('button', { name: 'Huỷ lời mời Tên an' })).toBeTruthy()
    expect(screen.getAllByRole('button', { name: /^Kết bạn/ })).toHaveLength(1)
    expect(socialService.invite).toHaveBeenCalledWith('an')
  })

  it('reports a failure', async () => {
    search.mockRejectedValue({ status: 500, message: 'x' })
    open('an')

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa tìm được')
  })

  it('tries again when Enter is pressed after an error', async () => {
    search.mockRejectedValueOnce({ status: 500, message: 'x' })
    search.mockResolvedValue({ items: [person('an')], hasNext: false })
    open('an')
    await screen.findByRole('alert')

    fireEvent.submit(screen.getByRole('search'))

    expect(await screen.findByText('@an')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('clears the error once loading more works', async () => {
    search.mockResolvedValueOnce({ items: [person('an')], hasNext: true })
    search.mockRejectedValueOnce({ status: 500, message: 'x' })
    search.mockResolvedValueOnce({ items: [person('anh')], hasNext: false })
    open('an')
    fireEvent.click(await screen.findByRole('button', { name: 'Xem thêm' }))
    await screen.findByRole('alert')

    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))

    await screen.findByText('@anh')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('says that it is searching', () => {
    search.mockImplementation(() => new Promise(() => {}))
    open('an')

    expect(screen.getByText('Đang tìm…')).toBeTruthy()
  })

  it('lets long words break and keeps names wide enough for buttons to drop below', async () => {
    search.mockResolvedValue({ items: [person('an')], hasNext: false })
    open('a'.repeat(60))

    expect(screen.getByRole('heading', { level: 1 }).className).toContain('wrap-anywhere')
    await screen.findByRole('list', { name: 'Kết quả' })
    expect(results().getByRole('link', { name: /Tên an/ }).className).toContain('flex-[1_1_14rem]')
  })
})
