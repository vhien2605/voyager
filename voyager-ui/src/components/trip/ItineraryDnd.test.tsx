import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { ItineraryViews } from '@/components/trip/ItineraryViews'
import { TripDetailPage } from '@/pages/TripDetail/TripDetailPage'
import { tripService } from '@/services/tripService'
import type { ActivityView, ItineraryView, TripDetail } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: { getTrip: vi.fn(), getItinerary: vi.fn(), updateActivity: vi.fn() },
}))
vi.mock('@/services/placeService', () => ({ placeService: { searchPlaces: vi.fn() } }))

const card = (
  id: string,
  dayIndex: number | null,
  position: number,
  times: [string, string] | null = null,
): ActivityView => ({
  id,
  kind: 'CUSTOM',
  title: id,
  place: null,
  dayIndex,
  position,
  startTime: times?.[0] ?? null,
  endTime: times?.[1] ?? null,
  note: null,
  warnings: [],
})

/** Dữ liệu của TC-012: ngày 1 [A, B, C], ngày 2 [D], Unscheduled trống. A là khối P1 08:00–09:30. */
const VIEW: ItineraryView = {
  revision: 4,
  days: [
    {
      index: 1,
      date: '2027-03-01',
      activities: [card('A', 1, 0, ['08:00', '09:30']), card('B', 1, 1), card('C', 1, 2)],
      legs: [],
      warningCount: 0,
    },
    { index: 2, date: '2027-03-02', activities: [card('D', 2, 0)], legs: [], warningCount: 0 },
  ],
  unscheduled: [],
  summary: { activityCount: 4, travelSeconds: 0, travelMeters: 0 },
}

/**
 * jsdom không dàn trang: đặt hình chữ nhật theo thứ tự trong DOM. Timeline: mỗi nhóm có đầu 40 px,
 * mỗi thẻ 80 px, chân 20 px. Lịch: cột rộng 176 px bắt đầu ở x = 56, khối theo `style.top`.
 */
function rectOf(el: Element): DOMRect {
  const box = (x: number, y: number, width: number, height: number) =>
    ({
      x,
      y,
      left: x,
      top: y,
      width,
      height,
      right: x + width,
      bottom: y + height,
      toJSON: () => ({}),
    }) as DOMRect
  const column = el.closest('[data-calendar-day]')
  if (column) {
    const left = 56 + (Number(column.getAttribute('data-calendar-day')) - 1) * 176
    if (el === column) return box(left, 40, 176, 960)
    if (el.hasAttribute('data-calendar-block')) {
      const style = (el as HTMLElement).style
      return box(left + 4, 40 + parseFloat(style.top), 168, parseFloat(style.height))
    }
  }
  if (!el.matches('[data-dnd-group],[data-activity-id]')) return box(0, 0, 0, 0)
  let y = 0
  for (const group of document.querySelectorAll('[data-dnd-group]')) {
    const top = y
    y += 40
    for (const item of group.querySelectorAll('[data-activity-id]')) {
      if (item === el) return box(0, y, 600, 80)
      y += 80
    }
    y += group.querySelector('[data-activity-id]') ? 20 : 60
    if (group === el) return box(0, top, 600, y - top)
  }
  return box(0, 0, 0, 0)
}

const original = Element.prototype.getBoundingClientRect
beforeAll(() => {
  Element.prototype.getBoundingClientRect = function (this: Element) {
    return rectOf(this)
  }
  Element.prototype.scrollIntoView = vi.fn()
})
afterAll(() => {
  Element.prototype.getBoundingClientRect = original
})

/** Cảm biến bàn phím của dnd-kit chỉ nghe phím sau một nhịp. */
const tick = () => act(() => new Promise((resolve) => setTimeout(resolve, 0)))

async function press(handle: HTMLElement, ...codes: string[]) {
  handle.focus()
  fireEvent.keyDown(handle, { code: 'Space', key: ' ' })
  await tick()
  for (const code of codes) {
    fireEvent.keyDown(handle, { code, key: code })
    await tick()
  }
  fireEvent.keyDown(handle, { code: 'Space', key: ' ' })
  await tick()
}

function renderViews(canEdit = true) {
  const onMove = vi.fn()
  render(
    <ItineraryViews
      view={VIEW}
      canEdit={canEdit}
      onAdd={vi.fn()}
      onEdit={vi.fn()}
      onRemove={vi.fn()}
      onMove={onMove}
    />,
  )
  return onMove
}

/** TC-012: kéo thả và nút bàn phím (FR-010, NFR-005). Mỗi thao tác gọi đúng một lệnh chuyển. */
describe('ItineraryDnd', () => {
  afterEach(cleanup)

  it('moves C to the top of day 1 with the keyboard sensor', async () => {
    const onMove = renderViews()
    // dnd-kit đi qua từng thẻ một: hai lần ArrowUp để C qua B rồi qua A.
    await press(screen.getByRole('button', { name: 'Kéo C' }), 'ArrowUp', 'ArrowUp')
    expect(onMove).toHaveBeenCalledTimes(1)
    expect(onMove.mock.calls[0][0].id).toBe('C')
    expect(onMove.mock.calls[0][1]).toEqual({ dayIndex: 1, position: 0 })
  })

  it('does not call the API when a card is dropped where it was', async () => {
    const onMove = renderViews()
    await press(screen.getByRole('button', { name: 'Kéo B' }))
    expect(onMove).not.toHaveBeenCalled()
  })

  it('drags a card into the unscheduled group', async () => {
    const onMove = renderViews()
    await press(screen.getByRole('button', { name: 'Kéo D' }), 'ArrowDown')
    expect(onMove).toHaveBeenCalledTimes(1)
    expect(onMove.mock.calls[0][0].id).toBe('D')
    expect(onMove.mock.calls[0][1]).toEqual({ dayIndex: null })
  })

  it('offers up, down and move-to-day buttons as the keyboard alternative', () => {
    const onMove = renderViews()
    const up = screen.getByRole('button', { name: 'Lên: A' }) as HTMLButtonElement
    expect(up.disabled).toBe(true)
    expect((screen.getByRole('button', { name: 'Xuống: C' }) as HTMLButtonElement).disabled).toBe(
      true,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Lên: C' }))
    expect(onMove).toHaveBeenLastCalledWith(expect.objectContaining({ id: 'C' }), {
      dayIndex: 1,
      position: 1,
    })
    fireEvent.click(screen.getByRole('button', { name: 'Xuống: A' }))
    expect(onMove).toHaveBeenLastCalledWith(expect.objectContaining({ id: 'A' }), {
      dayIndex: 1,
      position: 1,
    })

    const target = screen.getByRole('combobox', { name: 'Chuyển C sang ngày…' })
    const options = within(target)
      .getAllByRole('option')
      .map((o) => o.textContent)
    expect(options).toEqual(['Chuyển sang ngày…', 'Ngày 2', 'Chưa xếp lịch'])
    fireEvent.change(target, { target: { value: '2' } })
    expect(onMove).toHaveBeenLastCalledWith(expect.objectContaining({ id: 'C' }), {
      dayIndex: 2,
      position: 1,
    })
    fireEvent.change(screen.getByRole('combobox', { name: 'Chuyển D sang ngày…' }), {
      target: { value: 'none' },
    })
    expect(onMove).toHaveBeenLastCalledWith(expect.objectContaining({ id: 'D' }), {
      dayIndex: null,
    })
    expect(onMove).toHaveBeenCalledTimes(4)
  })

  it('drops block P1 on the 10:00 slot of day 2 in the calendar, keeping its length', async () => {
    const onMove = renderViews()
    fireEvent.click(screen.getByRole('tab', { name: 'Lịch' }))
    await press(
      screen.getByRole('button', { name: 'Kéo A 08:00–09:30' }),
      'ArrowRight',
      'ArrowDown',
      'ArrowDown',
      'ArrowDown',
      'ArrowDown',
    )
    expect(onMove).toHaveBeenCalledTimes(1)
    expect(onMove.mock.calls[0][1]).toEqual({
      dayIndex: 2,
      startTime: '10:00',
      endTime: '11:30',
    })
  })

  it('does not move a calendar block dropped back on its own slot', async () => {
    const onMove = renderViews()
    fireEvent.click(screen.getByRole('tab', { name: 'Lịch' }))
    await press(screen.getByRole('button', { name: 'Kéo A 08:00–09:30' }), 'ArrowDown', 'ArrowUp')
    expect(onMove).not.toHaveBeenCalled()
  })

  it('gives a VIEWER no drag handles and no ordering buttons', () => {
    renderViews(false)
    expect(screen.queryByRole('button', { name: /^Kéo / })).toBeNull()
    expect(screen.queryByRole('button', { name: /^(Lên|Xuống): / })).toBeNull()
    expect(screen.queryByRole('combobox')).toBeNull()
    fireEvent.click(screen.getByRole('tab', { name: 'Lịch' }))
    expect(screen.queryByRole('button', { name: /^Kéo / })).toBeNull()
  })

  it('labels every icon-only button', () => {
    renderViews()
    for (const button of screen.getAllByRole('button'))
      expect(button.getAttribute('aria-label') || button.textContent?.trim()).toBeTruthy()
  })
})

const TRIP: TripDetail = {
  id: 't1',
  name: 'Hội An 2 ngày',
  status: 'PLANNING',
  startDate: '2027-03-01',
  endDate: '2027-03-02',
  destinations: [],
  activityCount: 4,
  budgetVnd: null,
  myRole: 'EDITOR',
  cover: null,
  updatedAt: '2026-12-27T00:00:00Z',
  description: null,
  travelers: 2,
  goals: [],
  goalNote: null,
  revision: 4,
  members: [],
  dayCount: 2,
}

/** TC-012 bước 5: 412 thì tải lại lịch trình và báo. */
describe('TripDetailPage moves', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(tripService.getTrip).mockResolvedValue(TRIP)
    vi.mocked(tripService.getItinerary).mockResolvedValue(VIEW)
  })
  afterEach(cleanup)

  function renderPage() {
    render(
      <MemoryRouter initialEntries={['/trips/t1']}>
        <Routes>
          <Route path="/trips/:tripId" element={<TripDetailPage />} />
        </Routes>
      </MemoryRouter>,
    )
  }

  it('sends one PATCH with the revision and shows the new itinerary', async () => {
    const moved: ItineraryView = {
      ...VIEW,
      revision: 5,
      days: [
        { ...VIEW.days[0], activities: [VIEW.days[0].activities[0], VIEW.days[0].activities[2]] },
        { ...VIEW.days[1], activities: [VIEW.days[1].activities[0], card('B', 2, 1)] },
      ],
    }
    vi.mocked(tripService.updateActivity).mockResolvedValue(moved)
    renderPage()
    fireEvent.change(await screen.findByRole('combobox', { name: 'Chuyển B sang ngày…' }), {
      target: { value: '2' },
    })
    await waitFor(() =>
      expect(
        within(screen.getByRole('list', { name: /Ngày 2/ })).getAllByRole('button', {
          name: /^Kéo /,
        }),
      ).toHaveLength(2),
    )
    expect(tripService.updateActivity).toHaveBeenCalledTimes(1)
    expect(tripService.updateActivity).toHaveBeenCalledWith('t1', 4, 'B', {
      dayIndex: 2,
      position: 1,
    })
  })

  it('refetches the itinerary and tells the user when the move is stale', async () => {
    vi.mocked(tripService.updateActivity).mockRejectedValue({
      status: 412,
      message: 'x',
      code: 'STALE_REVISION',
    })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Lên: C' }))
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Lịch trình vừa được người khác sửa',
    )
    await waitFor(() => expect(tripService.getItinerary).toHaveBeenCalledTimes(2))
    expect(tripService.getTrip).toHaveBeenCalledTimes(2)
  })

  it('reports other move failures without reloading', async () => {
    vi.mocked(tripService.updateActivity).mockRejectedValue({ status: 503, message: 'x' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Lên: C' }))
    expect((await screen.findByRole('alert')).textContent).toContain('Chưa chuyển được hoạt động')
    expect(tripService.getItinerary).toHaveBeenCalledTimes(1)
  })
})
