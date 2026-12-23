import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { RequestsPage } from '@/pages/Friends/RequestsPage'
import { socialService } from '@/services/socialService'

vi.mock('@/services/socialService', () => ({
  socialService: { getRequests: vi.fn(), accept: vi.fn() },
}))
const social = vi.mocked(socialService)
const person = (username: string) => ({
  userId: username,
  username,
  displayName: `Tên ${username}`,
  avatar: { url512: null, url128: null },
  relationship: 'INCOMING' as const,
})
const open = (direction: 'INCOMING' | 'OUTGOING' = 'INCOMING') =>
  render(
    <MemoryRouter>
      <RequestsPage direction={direction} />
    </MemoryRouter>,
  )

describe('RequestsPage', () => {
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

    fireEvent.click(await screen.findByRole('button', { name: 'Chấp nhận' }))
    expect(await screen.findByRole('button', { name: 'Bạn bè' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))

    expect(await screen.findByText('@chi')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Bạn bè' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('reports a failure', async () => {
    social.getRequests.mockRejectedValue({ status: 500 })
    open()

    expect(await screen.findByRole('alert')).toBeTruthy()
  })
})
