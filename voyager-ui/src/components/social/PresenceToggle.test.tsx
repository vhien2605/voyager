import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PresenceToggle } from '@/components/social/PresenceToggle'
import { presenceService } from '@/services/presenceService'

vi.mock('@/services/presenceService', () => ({
  presenceService: { getVisible: vi.fn(), setVisible: vi.fn() },
}))
const api = vi.mocked(presenceService)
const toggle = () => screen.getByRole('switch', { name: 'Hiện khi tôi đang online' })
const checked = () => toggle().getAttribute('aria-checked')

describe('PresenceToggle', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('loads the choice and saves the other one', async () => {
    api.getVisible.mockResolvedValue(true)
    api.setVisible.mockImplementation(async (visible) => visible)
    render(<PresenceToggle />)

    await waitFor(() => expect(checked()).toBe('true'))
    expect(screen.getByText(/bạn cũng không thấy/)).toBeTruthy()
    fireEvent.click(toggle())

    await waitFor(() => expect(checked()).toBe('false'))
    expect(api.setVisible).toHaveBeenCalledWith(false)
  })

  it('saves once at a time', async () => {
    api.getVisible.mockResolvedValue(false)
    api.setVisible.mockImplementation(() => new Promise(() => {}))
    render(<PresenceToggle />)
    await waitFor(() => expect(toggle().hasAttribute('disabled')).toBe(false))

    fireEvent.click(toggle())
    fireEvent.click(toggle())

    expect(api.setVisible).toHaveBeenCalledTimes(1)
    expect(checked()).toBe('true')
  })

  it('goes back and says so when saving fails', async () => {
    api.getVisible.mockResolvedValue(true)
    api.setVisible.mockRejectedValue({ status: 503 })
    render(<PresenceToggle />)
    await waitFor(() => expect(checked()).toBe('true'))

    fireEvent.click(toggle())

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa đổi được')
    expect(checked()).toBe('true')
  })

  it('cannot be used when the choice cannot be loaded', async () => {
    api.getVisible.mockRejectedValue({ status: 503 })
    render(<PresenceToggle />)

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được')
    expect(toggle().hasAttribute('disabled')).toBe(true)
  })
})
