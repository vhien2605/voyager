import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ItineraryTimeline } from '@/components/trip/ItineraryTimeline'
import type { ActivityView, ItineraryView } from '@/types/trip'

const PLACE: ActivityView = {
  id: 'a1',
  kind: 'PLACE',
  title: 'Chùa Cầu',
  place: {
    id: 'p1',
    name: 'Chùa Cầu',
    categories: ['CULTURE'],
    latitude: 15.8,
    longitude: 108.3,
    photo: null,
    missing: true,
  },
  dayIndex: 1,
  position: 0,
  startTime: '16:30',
  endTime: '17:30',
  note: 'mua vé',
  warnings: [{ code: 'OVERLAP' }, { code: 'MAYBE_CLOSED', openingToday: '07:00–17:00' }],
}
const LOOSE: ActivityView = {
  ...PLACE,
  id: 'a2',
  kind: 'CUSTOM',
  title: 'Mua quà',
  place: null,
  dayIndex: null,
  startTime: null,
  endTime: null,
  note: null,
  warnings: [],
}
const VIEW: ItineraryView = {
  revision: 3,
  days: [
    { index: 1, date: '2027-03-01', activities: [PLACE], legs: [], warningCount: 1 },
    { index: 2, date: '2027-03-02', activities: [], legs: [], warningCount: 0 },
  ],
  unscheduled: [LOOSE],
  summary: { activityCount: 2, travelSeconds: 0, travelMeters: 0 },
}

function renderTimeline(view = VIEW, canEdit = true) {
  const handlers = { onAdd: vi.fn(), onEdit: vi.fn(), onRemove: vi.fn() }
  render(<ItineraryTimeline view={view} canEdit={canEdit} {...handlers} />)
  return handlers
}

/** TC-009, TC-011 phía FE: các ngày, giờ, cảnh báo và nhóm chưa xếp lịch. */
describe('ItineraryTimeline', () => {
  afterEach(cleanup)

  it('shows days in order with times, warnings and the unscheduled group', () => {
    renderTimeline()
    expect(screen.getByText('2 hoạt động')).toBeTruthy()
    const day1 = screen.getByRole('region', { name: 'Ngày 1 · Thứ Hai, 01/03' })
    expect(within(day1).getByText('1 cảnh báo')).toBeTruthy()
    expect(within(day1).getByText('16:30–17:30')).toBeTruthy()
    expect(within(day1).getByText('Trùng giờ')).toBeTruthy()
    expect(within(day1).getByText('Có thể đóng cửa · 07:00–17:00')).toBeTruthy()
    expect(within(day1).getByText('(không còn trong danh mục)')).toBeTruthy()
    expect(within(day1).getByText('mua vé')).toBeTruthy()
    const day2 = screen.getByRole('region', { name: 'Ngày 2 · Thứ Ba, 02/03' })
    expect(within(day2).getByText('Chưa có hoạt động nào')).toBeTruthy()
    const loose = screen.getByRole('region', { name: 'Chưa xếp lịch' })
    expect(within(loose).getByText('Chưa có giờ')).toBeTruthy()
    expect(within(loose).getByText('Mua quà')).toBeTruthy()
  })

  it('reports adds, edits and removals', () => {
    const { onAdd, onEdit, onRemove } = renderTimeline()
    const day2 = screen.getByRole('region', { name: 'Ngày 2 · Thứ Ba, 02/03' })
    fireEvent.click(within(day2).getByRole('button', { name: '+ Thêm hoạt động' }))
    expect(onAdd).toHaveBeenCalledWith(2)
    const loose = screen.getByRole('region', { name: 'Chưa xếp lịch' })
    fireEvent.click(within(loose).getByRole('button', { name: '+ Thêm hoạt động' }))
    expect(onAdd).toHaveBeenCalledWith(null)
    fireEvent.click(screen.getByRole('button', { name: 'Sửa Chùa Cầu' }))
    expect(onEdit).toHaveBeenCalledWith(PLACE)
    fireEvent.click(screen.getByRole('button', { name: 'Xoá Mua quà' }))
    expect(onRemove).toHaveBeenCalledWith(LOOSE)
  })

  it('asks for dates and offers no changes to a viewer', () => {
    renderTimeline({ ...VIEW, days: [] }, false)
    expect(screen.getByText('Đặt ngày cho chuyến đi để xếp lịch theo ngày.')).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  })
})
