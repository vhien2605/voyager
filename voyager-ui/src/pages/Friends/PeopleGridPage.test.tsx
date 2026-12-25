import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PresenceContext } from '@/contexts/presenceContext'
import { PeopleGridPage } from '@/pages/Friends/PeopleGridPage'
import { socialService } from '@/services/socialService'

vi.mock('@/services/socialService', () => ({
  socialService: { getRequests: vi.fn(), getConnections: vi.fn(), accept: vi.fn() },
}))
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: { profile: { sub: 'me' } } }) }))
const social = vi.mocked(socialService)
const person = (username: string) => ({
  userId: username,
  username,
  displayName: `Tên ${username}`,
  avatar: { url512: null, url128: null },
  relationship: 'INCOMING' as const,
})
const open = (source: 'INCOMING' | 'OUTGOING' | 'friends' = 'INCOMING') =>
  render(
    <MemoryRouter>
      <PeopleGridPage source={source} />
    </MemoryRouter>,
  )

describe('PeopleGridPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('says what to do when there are no invitations', async () => {
    social.getRequests.mockResolvedValue({ items: [], total: 0 })
    open()
    expect(await screen.findByText('Chưa có lời mời nào')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Tìm bạn bè' }).getAttribute('href')).toBe('/people')
    cleanup()

    open('OUTGOING')
    expect(await screen.findByText('Bạn chưa mời ai')).toBeTruthy()
  })

  it('accepts in place and loads more', async () => {
    social.getRequests.mockImplementation(async (_, page) => ({
      items: [person(page === 0 ? 'an' : 'chi')],
      total: 2,
    }))
    social.accept.mockResolvedValue('FRIENDS')
    open()

    fireEvent.click(await screen.findByRole('button', { name: 'Chấp nhận Tên an' }))
    expect(await screen.findByRole('button', { name: 'Bạn bè Tên an' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))

    expect(await screen.findByText('@chi')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Bạn bè Tên an' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('lists my own friends', async () => {
    social.getConnections.mockResolvedValue({ items: [person('an')], total: 1 })
    open('friends')

    expect(await screen.findByRole('heading', { name: 'Tất cả bạn bè (1)' })).toBeTruthy()
    expect(social.getConnections).toHaveBeenCalledWith('me', 'friends', 0)
  })

  it('marks only the friends who are online', async () => {
    social.getConnections.mockResolvedValue({ items: [person('an'), person('chi')], total: 2 })
    render(
      <PresenceContext value={new Set(['an'])}>
        <MemoryRouter>
          <PeopleGridPage source="friends" />
        </MemoryRouter>
      </PresenceContext>,
    )

    const dot = await screen.findByRole('img', { name: 'Đang online' })
    expect(screen.getAllByRole('img', { name: 'Đang online' })).toHaveLength(1)
    expect(dot.closest('li')!.textContent).toContain('@an')
  })

  it('reports a failure', async () => {
    social.getRequests.mockRejectedValue({ status: 500 })
    open()

    expect(await screen.findByRole('alert')).toBeTruthy()
  })

  /** Máy chủ phân trang theo offset: người đã xử lý rời khỏi danh sách của nó. */
  function server(count: number) {
    const rows = Array.from({ length: count }, (_, i) => person(`p${String(i).padStart(2, '0')}`))
    social.getRequests.mockImplementation(async (_, page) => ({
      items: rows.slice(page * 20, page * 20 + 20),
      total: rows.length,
    }))
    const leave = (id: string) =>
      rows.splice(
        rows.findIndex((it) => it.userId === id),
        1,
      )
    social.accept.mockImplementation(async (id) => {
      leave(id)
      return 'FRIENDS'
    })
    return rows
  }
  // Tra theo nhãn: tra theo vai trò trên vài chục thẻ quá chậm, ca dài vượt 5 giây của Vitest.
  const accept = async (name: string) => {
    fireEvent.click(screen.getByLabelText(`Chấp nhận Tên ${name}`))
    await screen.findByLabelText(`Bạn bè Tên ${name}`)
  }
  const more = () => fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))
  const shown = () => screen.getAllByRole('listitem')

  it('skips nobody after some were accepted', async () => {
    server(25)
    open()
    await screen.findByText('@p00')
    await accept('p00')
    await accept('p01')

    more()

    await screen.findByText('@p24')
    expect(shown()).toHaveLength(25)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('leaves no dead button after many were accepted', async () => {
    server(45)
    open()
    await screen.findByText('@p00')
    for (let i = 0; i < 20; i++) await accept(`p${String(i).padStart(2, '0')}`)

    more()
    await screen.findByText('@p39')
    more()

    await screen.findByText('@p44')
    expect(shown()).toHaveLength(45)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('shows each person once when new ones were put in front', async () => {
    const rows = server(25)
    open()
    await screen.findByText('@p00')
    rows.unshift(person('new1'), person('new2'))

    more()
    await screen.findByText('@p24')
    expect(shown()).toHaveLength(25)
    more()

    await screen.findByText('@new1')
    expect(shown()).toHaveLength(27)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('loses no page on a double click or a retry, and clears the error', async () => {
    server(45)
    open()
    await screen.findByText('@p00')
    const answer = social.getRequests.getMockImplementation()!
    social.getRequests.mockRejectedValueOnce({ status: 500 })

    more()
    expect(await screen.findByRole('alert')).toBeTruthy()
    social.getRequests.mockClear()
    more()
    more()

    await screen.findByText('@p20')
    expect(social.getRequests.mock.calls).toEqual([['INCOMING', 1]])
    expect(screen.queryByRole('alert')).toBeNull()
    social.getRequests.mockImplementation(answer)
    more()
    await screen.findByText('@p44')
    expect(shown()).toHaveLength(45)
  })

  it('says that it is loading', () => {
    social.getRequests.mockImplementation(() => new Promise(() => {}))
    open()

    expect(screen.getByText('Đang tải…')).toBeTruthy()
  })

  it('offers to write from the friends list only, to friends only', async () => {
    const an = { ...person('an'), relationship: 'FRIENDS' as const }
    social.getConnections.mockResolvedValue({ items: [an, person('chi')], total: 2 })
    open('friends')
    expect(await screen.findByRole('button', { name: 'Nhắn tin Tên an' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Nhắn tin Tên chi' })).toBeNull()
    cleanup()

    social.getRequests.mockResolvedValue({ items: [an], total: 1 })
    open()
    await screen.findByText('@an')
    expect(screen.queryByRole('button', { name: /Nhắn tin/ })).toBeNull()
  })
})
