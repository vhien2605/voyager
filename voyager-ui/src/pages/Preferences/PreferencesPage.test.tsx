import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PreferencesPage } from '@/pages/Preferences/PreferencesPage'
import { userService } from '@/services/userService'

vi.mock('@/services/userService', () => ({
  userService: { getMe: vi.fn(), putPreferences: vi.fn(), setPersonalization: vi.fn() },
}))

const users = vi.mocked(userService)
const preferences = {
  styles: ['FOOD'],
  interests: [],
  budgetMinor: null,
  budgetCurrency: null,
}

async function open() {
  users.getMe.mockResolvedValue({ currency: 'VND', preferences } as never)
  render(<PreferencesPage />)
  await screen.findByRole('button', { name: 'Lưu sở thích' })
}

const save = () => fireEvent.click(screen.getByRole('button', { name: 'Lưu sở thích' }))

describe('PreferencesPage', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('sends the chosen codes and a whole-number budget', async () => {
    await open()
    users.putPreferences.mockResolvedValue(preferences)

    fireEvent.click(screen.getByLabelText('Ẩm thực', { selector: '[name="styles"]' }))
    fireEvent.click(screen.getByLabelText('Thiên nhiên'))
    fireEvent.click(screen.getByLabelText('Cà phê'))
    fireEvent.change(screen.getByLabelText('Ngân sách mỗi chuyến'), {
      target: { value: '20000000' },
    })
    save()

    expect(await screen.findByText('Đã lưu sở thích.')).toBeTruthy()
    expect(users.putPreferences).toHaveBeenCalledWith({
      styles: ['NATURE'],
      interests: ['CAFE'],
      budgetMinor: 20000000,
      budgetCurrency: 'VND',
    })
  })

  it('leaves the budget out when the box is empty', async () => {
    await open()
    users.putPreferences.mockResolvedValue(preferences)

    save()

    await screen.findByText('Đã lưu sở thích.')
    expect(users.putPreferences).toHaveBeenCalledWith({
      styles: ['FOOD'],
      interests: [],
      budgetMinor: null,
      budgetCurrency: null,
    })
  })

  it('converts a budget in a currency with cents to minor units', async () => {
    users.getMe.mockResolvedValue({
      currency: 'USD',
      preferences: { ...preferences, budgetMinor: 150050, budgetCurrency: 'USD' },
    } as never)
    users.putPreferences.mockResolvedValue(preferences)
    render(<PreferencesPage />)

    const budget = await screen.findByLabelText('Ngân sách mỗi chuyến')
    expect((budget as HTMLInputElement).value).toBe('1500.5')
    save()

    await screen.findByText('Đã lưu sở thích.')
    expect(users.putPreferences).toHaveBeenCalledWith(
      expect.objectContaining({ budgetMinor: 150050, budgetCurrency: 'USD' }),
    )
  })

  it('saves the personalisation switch at once, and puts it back when that fails', async () => {
    users.getMe.mockResolvedValue({
      currency: 'VND',
      preferences: { ...preferences, personalized: true },
    } as never)
    users.setPersonalization.mockResolvedValueOnce()
    users.setPersonalization.mockRejectedValueOnce({ status: 503 })
    render(<PreferencesPage />)
    const toggle = (await screen.findByRole('switch', {
      name: /Cá nhân hoá bảng tin/,
    })) as HTMLInputElement
    expect(toggle.checked).toBe(true)

    fireEvent.click(toggle)

    expect(users.setPersonalization).toHaveBeenLastCalledWith(false)
    await vi.waitFor(() => expect(toggle.checked).toBe(false))
    expect(users.putPreferences).not.toHaveBeenCalled()

    fireEvent.click(toggle)

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
    expect(toggle.checked).toBe(false)
  })

  it('says so when saving or loading fails', async () => {
    await open()
    users.putPreferences.mockRejectedValue({ status: 500 })
    save()
    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được')
    cleanup()

    users.getMe.mockRejectedValue({ status: 500 })
    render(<PreferencesPage />)
    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được')
  })
})
