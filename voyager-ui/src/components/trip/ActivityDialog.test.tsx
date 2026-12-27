import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ActivityDialog } from '@/components/trip/ActivityDialog'
import { placeService } from '@/services/placeService'
import type { PlaceSummary } from '@/types/place'
import type { ActivityView } from '@/types/trip'

vi.mock('@/services/placeService', () => ({ placeService: { searchPlaces: vi.fn() } }))
const searchPlaces = vi.mocked(placeService.searchPlaces)

const DAYS = [
  { index: 1, date: '2027-03-01' },
  { index: 2, date: '2027-03-02' },
]
const FOUND = {
  id: 'p1',
  name: 'Chùa Cầu',
  area: 'Hội An',
  categories: ['CULTURE'],
} as unknown as PlaceSummary
const CUSTOM: ActivityView = {
  id: 'a1',
  kind: 'CUSTOM',
  title: 'Cà phê',
  place: null,
  dayIndex: 1,
  position: 0,
  startTime: '08:00',
  endTime: '09:00',
  note: 'muối',
  warnings: [],
}

function renderDialog(props: Partial<Parameters<typeof ActivityDialog>[0]> = {}) {
  const onSubmit = vi.fn().mockResolvedValue(undefined)
  const onClose = vi.fn()
  render(
    <ActivityDialog days={DAYS} defaultDay={1} onSubmit={onSubmit} onClose={onClose} {...props} />,
  )
  return { onSubmit: (props.onSubmit as typeof onSubmit) ?? onSubmit, onClose }
}

const submit = (label = 'Thêm') => fireEvent.click(screen.getByRole('button', { name: label }))
const type = (label: string, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } })

/** TC-009 phía FE: chọn Place hoặc việc tự do, ngày, giờ, ghi chú. */
describe('ActivityDialog', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    HTMLDialogElement.prototype.showModal ??= vi.fn()
    HTMLDialogElement.prototype.close ??= vi.fn()
  })
  afterEach(cleanup)

  it('searches the catalogue and adds the chosen place with suggested times', async () => {
    searchPlaces.mockResolvedValue({ items: [FOUND], page: 0, size: 20, total: 1 })
    const { onSubmit } = renderDialog()
    submit()
    expect(await screen.findByText('Chọn một địa điểm')).toBeTruthy()

    type('Tìm địa điểm', ' chùa ')
    fireEvent.click(screen.getByRole('button', { name: 'Tìm' }))
    fireEvent.click(await screen.findByRole('button', { name: /Chùa Cầu/ }))
    expect(screen.getByText('Đã chọn: Chùa Cầu')).toBeTruthy()
    expect(searchPlaces).toHaveBeenCalledWith({ q: 'chùa' })
    expect(screen.getByText('Bỏ trống giờ để Voyager gợi ý theo lịch ngày đó.')).toBeTruthy()
    submit()
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        placeId: 'p1',
        title: undefined,
        dayIndex: 1,
        startTime: null,
        endTime: null,
        note: null,
      }),
    )
  })

  it('says when the search finds nothing or fails, and searches on Enter', async () => {
    searchPlaces.mockResolvedValueOnce({ items: [], page: 0, size: 20, total: 0 })
    renderDialog()
    fireEvent.click(screen.getByRole('button', { name: 'Tìm' }))
    expect(searchPlaces).not.toHaveBeenCalled()
    type('Tìm địa điểm', 'xyz')
    fireEvent.keyDown(screen.getByLabelText('Tìm địa điểm'), { key: 'Enter' })
    expect(await screen.findByText('Không có địa điểm phù hợp.')).toBeTruthy()
    searchPlaces.mockRejectedValueOnce(new Error('down'))
    fireEvent.keyDown(screen.getByLabelText('Tìm địa điểm'), { key: 'a' })
    fireEvent.click(screen.getByRole('button', { name: 'Tìm' }))
    expect(await screen.findByText('Chưa tìm được. Thử lại sau.')).toBeTruthy()
  })

  it('checks a custom activity before sending it', async () => {
    const { onSubmit } = renderDialog({ defaultDay: null })
    fireEvent.click(screen.getByLabelText('Việc tự do'))
    submit()
    expect(await screen.findByText('Nhập tên hoạt động')).toBeTruthy()
    type('Tên hoạt động', 'x'.repeat(121))
    type('Ghi chú', 'n'.repeat(501))
    submit()
    expect(await screen.findByText('Tối đa 120 ký tự')).toBeTruthy()
    expect(screen.getByText('Tối đa 500 ký tự')).toBeTruthy()
    expect(screen.getByLabelText('Bắt đầu')).toHaveProperty('disabled', true)

    type('Tên hoạt động', ' Ăn trưa ')
    type('Ghi chú', '')
    type('Ngày', '2')
    type('Bắt đầu', '12:00')
    submit()
    expect(await screen.findByText('Nhập cả giờ bắt đầu và giờ kết thúc')).toBeTruthy()
    type('Kết thúc', '11:00')
    submit()
    expect(await screen.findByText('Giờ kết thúc phải sau giờ bắt đầu')).toBeTruthy()
    type('Kết thúc', '13:00')
    submit()
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        placeId: undefined,
        title: 'Ăn trưa',
        dayIndex: 2,
        startTime: '12:00',
        endTime: '13:00',
        note: null,
      }),
    )
  })

  it('edits an activity and explains server refusals', async () => {
    const onSubmit = vi
      .fn()
      .mockRejectedValueOnce({ status: 422, code: 'DAY_OUT_OF_RANGE' })
      .mockRejectedValueOnce({ status: 403 })
      .mockRejectedValueOnce({ status: 500 })
    renderDialog({ initial: CUSTOM, onSubmit })
    expect(screen.getByRole('heading', { name: 'Sửa hoạt động' })).toBeTruthy()
    expect(screen.getByLabelText('Tên hoạt động')).toHaveProperty('value', 'Cà phê')
    submit('Lưu')
    expect(await screen.findByText('Ngày này không còn trong chuyến đi.')).toBeTruthy()
    submit('Lưu')
    expect(await screen.findByText('Bạn chỉ có quyền xem chuyến đi này.')).toBeTruthy()
    submit('Lưu')
    expect(await screen.findByText('Chưa lưu được hoạt động. Thử lại sau.')).toBeTruthy()
    expect(onSubmit).toHaveBeenLastCalledWith({
      placeId: undefined,
      title: 'Cà phê',
      dayIndex: 1,
      startTime: '08:00',
      endTime: '09:00',
      note: 'muối',
    })
  })

  it('shows the place name when editing a place activity', () => {
    renderDialog({
      initial: {
        ...CUSTOM,
        kind: 'PLACE',
        title: 'Chùa Cầu',
        dayIndex: null,
        startTime: null,
        endTime: null,
        note: null,
      },
    })
    expect(screen.getByText('Chùa Cầu')).toBeTruthy()
    expect(screen.queryByLabelText('Tên hoạt động')).toBeNull()
    expect(screen.getByLabelText('Ngày')).toHaveProperty('value', '')
  })
})
