import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AiConsentPage } from '@/pages/AiConsent/AiConsentPage'
import { userService } from '@/services/userService'

vi.mock('@/services/userService', () => ({
  userService: { getMe: vi.fn(), putConsent: vi.fn() },
}))

const users = vi.mocked(userService)
const consents = { profile: true, interests: true, budget: true, activity: true }
const box = (name: RegExp) => screen.getByRole('checkbox', { name }) as HTMLInputElement

describe('AiConsentPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  async function open() {
    users.getMe.mockResolvedValue({ consents } as never)
    render(<AiConsentPage />)
    await screen.findByRole('checkbox', { name: /Ngân sách/ })
  }

  it('saves one group as soon as it is switched', async () => {
    await open()
    users.putConsent.mockResolvedValue({ ...consents, budget: false })

    fireEvent.click(box(/Ngân sách/))

    await waitFor(() => expect(box(/Ngân sách/).checked).toBe(false))
    expect(users.putConsent).toHaveBeenCalledWith('budget', false)
    expect(box(/Hồ sơ cơ bản/).checked).toBe(true)
  })

  it('keeps the old value and says so when saving fails', async () => {
    await open()
    users.putConsent.mockRejectedValue({ status: 500 })

    fireEvent.click(box(/Ngân sách/))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
    expect(box(/Ngân sách/).checked).toBe(true)
  })

  it('says so when loading fails', async () => {
    users.getMe.mockRejectedValue({ status: 500 })
    render(<AiConsentPage />)

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được')
  })
})
