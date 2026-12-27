import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ItineraryCalendar } from '@/components/trip/ItineraryCalendar'
import { TC011 } from '@/components/trip/itineraryFixture'

/** TC-011 bước 2 và 7: khối theo giờ, lưới bắt đầu từ giờ sớm nhất, hàng "Chưa có giờ". */
describe('ItineraryCalendar', () => {
  afterEach(cleanup)

  it('places blocks by time on a grid that starts at the earliest hour', () => {
    const onEdit = vi.fn()
    render(<ItineraryCalendar view={TC011} canEdit onEdit={onEdit} onMove={vi.fn()} />)
    const hours = screen.getAllByTestId('calendar-hour').map((h) => h.textContent)
    expect(hours[0]).toBe('05:00')
    // 08:00 cách 05:00 là 180 phút; 0,8 px mỗi phút. P1 dài 90 phút.
    const p1 = screen.getByRole('button', { name: 'P1 08:00–09:30' })
    const block = (button: HTMLElement) =>
      button.closest<HTMLElement>('[data-calendar-block]')!.style
    expect(block(p1).top).toBe('144px')
    expect(block(p1).height).toBe('72px')
    expect(block(screen.getByRole('button', { name: 'P3 05:30–06:30' })).top).toBe('24px')
    expect(screen.getByRole('columnheader', { name: /^Ngày 1/ })).toBeTruthy()

    const untimed = screen.getByRole('region', { name: 'Chưa có giờ' })
    expect(within(untimed).getByText('W')).toBeTruthy()
    fireEvent.click(p1)
    expect(onEdit).toHaveBeenCalledWith(TC011.days[0].activities[0])
  })

  it('asks for dates and lets a viewer only look', () => {
    render(
      <ItineraryCalendar
        view={{ ...TC011, days: [] }}
        canEdit={false}
        onEdit={vi.fn()}
        onMove={vi.fn()}
      />,
    )
    expect(screen.getByText('Đặt ngày cho chuyến đi để xếp lịch')).toBeTruthy()
    cleanup()
    render(<ItineraryCalendar view={TC011} canEdit={false} onEdit={vi.fn()} onMove={vi.fn()} />)
    expect(screen.queryByRole('button')).toBeNull()
    expect(screen.getByText('P1')).toBeTruthy()
  })
})
