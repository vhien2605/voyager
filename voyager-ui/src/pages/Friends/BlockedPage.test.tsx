import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BlockedPage } from '@/pages/Friends/BlockedPage'
import { socialService } from '@/services/socialService'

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

    fireEvent.click(screen.getByRole('button', { name: 'Bỏ chặn' }))

    expect(await screen.findByText('Bạn chưa chặn ai')).toBeTruthy()
    expect(social.unblock).toHaveBeenCalledWith('1')
  })

  it('keeps the person when unblocking fails', async () => {
    social.unblock.mockRejectedValue({ status: 500 })
    render(<BlockedPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Bỏ chặn' }))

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

    fireEvent.click(screen.getByRole('button', { name: 'Bỏ chặn' }))

    expect(await screen.findByText('Bạn chưa chặn ai')).toBeTruthy()
    expect(social.unblock).toHaveBeenCalledWith('1')
  })
})
