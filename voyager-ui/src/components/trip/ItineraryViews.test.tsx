import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ItineraryViews } from '@/components/trip/ItineraryViews'
import { TC011 } from '@/components/trip/itineraryFixture'

function renderViews(view = TC011) {
  const props = { onAdd: vi.fn(), onEdit: vi.fn(), onRemove: vi.fn(), onMove: vi.fn() }
  render(
    <MemoryRouter>
      <ItineraryViews view={view} canEdit {...props} />
    </MemoryRouter>,
  )
  return props
}

/** TC-011 bước 1, 3, 6: ba màn đọc cùng một payload, đổi màn không gọi API. */
describe('ItineraryViews', () => {
  afterEach(cleanup)

  it('switches between timeline, calendar and map from one payload', async () => {
    renderViews()
    expect(screen.getByRole('tab', { name: 'Timeline' }).getAttribute('aria-selected')).toBe('true')
    // Tóm tắt của ngày 1: 3 hoạt động, di chuyển 0h37.
    expect(screen.getByText('3 hoạt động · Di chuyển 0h37')).toBeTruthy()
    expect(screen.getByText('Di chuyển 37 phút · 31,4 km')).toBeTruthy()

    fireEvent.click(screen.getByRole('tab', { name: 'Lịch' }))
    expect(screen.getByRole('button', { name: 'P1 08:00–09:30' })).toBeTruthy()

    fireEvent.click(screen.getByRole('tab', { name: 'Bản đồ' }))
    expect(await screen.findByRole('button', { name: 'Cả chuyến' })).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Ngày 3' }))
    expect(await screen.findByText('Ngày này chưa có địa điểm trên bản đồ')).toBeTruthy()
  })

  it('asks for dates on the map too', async () => {
    renderViews({ ...TC011, days: [] })
    fireEvent.click(screen.getByRole('tab', { name: 'Bản đồ' }))
    expect(await screen.findByText('Đặt ngày cho chuyến đi để xếp lịch')).toBeTruthy()
  })
})
