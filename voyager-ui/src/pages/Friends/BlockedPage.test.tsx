import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BlockedPage } from '@/pages/Friends/BlockedPage'
import { forgetKeptLists } from '@/hooks/usePostList'
import { socialService } from '@/services/socialService'

vi.mock('@/hooks/usePostList', () => ({ forgetKeptLists: vi.fn() }))
vi.mock('@/services/socialService', () => ({
  socialService: { getBlocked: vi.fn(), unblock: vi.fn() },
}))
const social = vi.mocked(socialService)
const an = {
  userId: '1',
  username: 'an',
  displayName: 'An Lê',
  avatar: { url512: null, url128: null },
  relationship: 'NONE' as const,
}

describe('BlockedPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    social.getBlocked.mockResolvedValue({ items: [an], total: 1 })
  })
  afterEach(cleanup)

  it('unblocks in place, without linking to a profile that cannot be opened', async () => {
    social.unblock.mockResolvedValue()
    render(<BlockedPage />)
    expect(await screen.findByRole('heading', { name: 'Đã chặn (1)' })).toBeTruthy()
    expect(screen.queryByRole('link')).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: 'Bỏ chặn An Lê' }))

    expect(await screen.findByText('Bạn chưa chặn ai')).toBeTruthy()
    expect(social.unblock).toHaveBeenCalledWith('1')
    expect(forgetKeptLists).toHaveBeenCalled()
  })

  it('keeps the person when unblocking fails', async () => {
    social.unblock.mockRejectedValue({ status: 500 })
    render(<BlockedPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Bỏ chặn An Lê' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa bỏ chặn được')
    expect(screen.getByText('An Lê')).toBeTruthy()
  })

  it('shows a neutral row for someone who blocks me back, and can still unblock', async () => {
    social.getBlocked.mockResolvedValue({
      items: [{ ...an, username: null, displayName: null }],
      total: 1,
    })
    social.unblock.mockResolvedValue()
    render(<BlockedPage />)

    expect(await screen.findByText('Người dùng không hiển thị')).toBeTruthy()
    expect(screen.getByRole('listitem').textContent).not.toContain('@')
    expect(screen.queryByRole('img')).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: 'Bỏ chặn Người dùng không hiển thị' }))

    expect(await screen.findByText('Bạn chưa chặn ai')).toBeTruthy()
    expect(social.unblock).toHaveBeenCalledWith('1')
  })

  const people = (count: number) =>
    Array.from({ length: count }, (_, i) => ({ ...an, userId: `${i}`, displayName: `Người ${i}` }))
  const unblockButton = (i: number) => screen.getByRole('button', { name: `Bỏ chặn Người ${i}` })

  it('skips nobody after unblocking, and keeps each row locked until its own answer', async () => {
    const rows = people(22)
    social.getBlocked.mockImplementation(async (page) => ({
      items: rows.slice(page * 20, page * 20 + 20),
      total: rows.length,
    }))
    const answers = new Map<string, () => void>()
    social.unblock.mockImplementation(
      (id) =>
        new Promise((done) =>
          answers.set(id, () => {
            rows.splice(
              rows.findIndex((it) => it.userId === id),
              1,
            )
            done()
          }),
        ),
    )
    render(<BlockedPage />)
    await screen.findByText('Người 0')
    fireEvent.click(unblockButton(0))
    fireEvent.click(unblockButton(1))
    await act(async () => answers.get('0')!())
    expect((unblockButton(1) as HTMLButtonElement).disabled).toBe(true)
    await act(async () => answers.get('1')!())

    fireEvent.click(screen.getByRole('button', { name: 'Xem thêm' }))

    await screen.findByText('Người 21')
    expect(screen.getAllByRole('listitem')).toHaveLength(20)
    expect(screen.queryByRole('button', { name: 'Xem thêm' })).toBeNull()
  })

  it('moves focus to the next row after unblocking', async () => {
    social.getBlocked.mockResolvedValue({ items: people(2), total: 2 })
    social.unblock.mockResolvedValue()
    render(<BlockedPage />)
    const first = await screen.findByRole('button', { name: 'Bỏ chặn Người 0' })
    first.focus()

    fireEvent.click(first)

    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1))
    expect(document.activeElement).toBe(unblockButton(1))
  })
})
