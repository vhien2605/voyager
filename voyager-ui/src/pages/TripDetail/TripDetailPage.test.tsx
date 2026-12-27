import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TripDetailPage } from '@/pages/TripDetail/TripDetailPage'
import { tripService } from '@/services/tripService'
import type { ActivityView, ItineraryView, TripDetail } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: {
    getTrip: vi.fn(),
    getRegions: vi.fn(),
    updateTrip: vi.fn(),
    replaceDestinations: vi.fn(),
    changeStatus: vi.fn(),
    deleteTrip: vi.fn(),
    getItinerary: vi.fn(),
    addActivity: vi.fn(),
    updateActivity: vi.fn(),
    removeActivity: vi.fn(),
    listVersions: vi.fn(),
    saveVersion: vi.fn(),
    restoreVersion: vi.fn(),
    copyTrip: vi.fn(),
  },
}))
vi.mock('@/services/placeService', () => ({ placeService: { searchPlaces: vi.fn() } }))

const getTrip = vi.mocked(tripService.getTrip)
const getRegions = vi.mocked(tripService.getRegions)
const updateTrip = vi.mocked(tripService.updateTrip)
const replaceDestinations = vi.mocked(tripService.replaceDestinations)
const changeStatus = vi.mocked(tripService.changeStatus)
const deleteTrip = vi.mocked(tripService.deleteTrip)
const getItinerary = vi.mocked(tripService.getItinerary)
const addActivity = vi.mocked(tripService.addActivity)
const updateActivity = vi.mocked(tripService.updateActivity)
const removeActivity = vi.mocked(tripService.removeActivity)
const listVersions = vi.mocked(tripService.listVersions)
const saveVersion = vi.mocked(tripService.saveVersion)
const restoreVersion = vi.mocked(tripService.restoreVersion)

const TRIP: TripDetail = {
  id: 't1',
  name: 'Hội An 2 ngày',
  status: 'DRAFT',
  startDate: '2027-01-26',
  endDate: '2027-01-27',
  destinations: [
    { kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' },
    { kind: 'PROVINCE', code: 'DA_NANG', name: 'Đà Nẵng' },
  ],
  activityCount: 0,
  budgetVnd: 20000000,
  myRole: 'OWNER',
  cover: null,
  updatedAt: '2026-12-27T00:00:00Z',
  description: 'Đi cùng gia đình',
  travelers: 4,
  goals: ['CULTURE', 'NATURE'],
  goalNote: 'săn mây',
  revision: 1,
  members: [
    {
      userId: 'u1',
      role: 'OWNER',
      displayName: 'Lan',
      username: 'lan',
      avatarUrl: null,
    },
    { userId: 'u2', role: 'EDITOR', displayName: null, username: null, avatarUrl: null },
  ],
  dayCount: 2,
}

const EMPTY: ItineraryView = {
  revision: 1,
  days: [
    { index: 1, date: '2027-01-26', activities: [], legs: [], warningCount: 0 },
    { index: 2, date: '2027-01-27', activities: [], legs: [], warningCount: 0 },
  ],
  unscheduled: [],
  summary: { activityCount: 0, travelSeconds: 0, travelMeters: 0 },
}
const LUNCH: ActivityView = {
  id: 'a1',
  kind: 'CUSTOM',
  title: 'Ăn trưa',
  place: null,
  dayIndex: 1,
  position: 0,
  startTime: '12:00',
  endTime: '13:00',
  note: null,
  warnings: [],
}
const WITH_LUNCH = (revision: number): ItineraryView => ({
  ...EMPTY,
  revision,
  days: [{ ...EMPTY.days[0], activities: [LUNCH] }, EMPTY.days[1]],
  summary: { ...EMPTY.summary, activityCount: 1 },
})

function renderPage(id = 't1') {
  render(
    <MemoryRouter initialEntries={[`/trips/${id}`]}>
      <Routes>
        <Route path="/trips/:tripId" element={<TripDetailPage />} />
        <Route path="/trips" element={<p>Danh sách chuyến đi</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

/** TC-001 (đọc lại) và TC-003 (người ngoài nhận 404) phía FE. */
describe('TripDetailPage', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    getItinerary.mockResolvedValue(EMPTY)
  })
  afterEach(cleanup)

  it('shows the trip details and its status', async () => {
    getTrip.mockResolvedValue(TRIP)
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Hội An 2 ngày' })).toBeTruthy()
    expect(getTrip).toHaveBeenCalledWith('t1')
    expect(screen.getByRole('status', { name: 'Trạng thái' }).textContent).toContain('Nháp')
    expect(screen.getByText('26/01/2027 – 27/01/2027 · 2 ngày')).toBeTruthy()
    expect(screen.getByText('4 người')).toBeTruthy()
    expect(screen.getByText('20.000.000 ₫')).toBeTruthy()
    expect(screen.getByText('Hội An, Đà Nẵng')).toBeTruthy()
    expect(screen.getByText('Văn hoá, Thiên nhiên · săn mây')).toBeTruthy()
    expect(screen.getByText('Đi cùng gia đình')).toBeTruthy()
    await waitFor(() => expect(document.title).toBe('Hội An 2 ngày · Voyager'))
    // Lịch trình là tab mặc định; chưa có hoạt động.
    expect(screen.getByRole('tab', { name: 'Lịch trình' }).getAttribute('aria-selected')).toBe(
      'true',
    )
    expect(await screen.findAllByText('Chưa có hoạt động nào')).toHaveLength(3)
    expect(screen.getByText('0 hoạt động')).toBeTruthy()
    expect(getItinerary).toHaveBeenCalledWith('t1')
  })

  it('lists members with their roles', async () => {
    getTrip.mockResolvedValue(TRIP)
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    fireEvent.click(screen.getByRole('tab', { name: 'Thành viên' }))

    const list = screen.getByRole('list', { name: 'Thành viên' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows[0].textContent).toContain('Lan')
    expect(rows[0].textContent).toContain('Chủ chuyến đi')
    // Tên chưa đọc được từ user-service thì vẫn hiện vai trò.
    expect(rows[1].textContent).toContain('Thành viên Voyager')
    expect(rows[1].textContent).toContain('Cùng lên kế hoạch')
  })

  it('fills in what is missing on a bare trip', async () => {
    getTrip.mockResolvedValue({
      ...TRIP,
      startDate: null,
      endDate: null,
      destinations: [],
      budgetVnd: null,
      goals: [],
      goalNote: null,
      description: null,
      travelers: 1,
      dayCount: 0,
    })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    expect(screen.getByText('Chưa chọn ngày')).toBeTruthy()
    expect(screen.getByText('Chưa chọn điểm đến')).toBeTruthy()
    expect(screen.getByText('Chưa đặt ngân sách')).toBeTruthy()
    expect(screen.getByText('Chưa chọn mục tiêu')).toBeTruthy()
    expect(screen.getByText('1 người')).toBeTruthy()
  })

  it('says the trip does not exist to someone outside it', async () => {
    getTrip.mockRejectedValue({ status: 404, message: 'x', code: 'TRIP_NOT_FOUND' })
    renderPage('other')

    expect(await screen.findByRole('heading', { name: 'Không tìm thấy chuyến đi' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Về danh sách chuyến đi' }).getAttribute('href')).toBe(
      '/trips',
    )
  })

  it('reports other failures', async () => {
    getTrip.mockRejectedValue({ status: 503, message: 'x' })
    renderPage()

    expect((await screen.findByRole('alert')).textContent).toContain('Không tải được chuyến đi')
  })

  it('moves the trip to the next status and shows it', async () => {
    getTrip.mockResolvedValue(TRIP)
    changeStatus.mockResolvedValue({ ...TRIP, status: 'PLANNING', revision: 2 })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    fireEvent.click(screen.getByRole('button', { name: 'Lên kế hoạch' }))

    await screen.findByRole('button', { name: 'Xác nhận' })
    expect(changeStatus).toHaveBeenCalledWith('t1', 1, 'PLANNING')
    expect(screen.getByRole('status', { name: 'Trạng thái' }).textContent).toContain(
      'Đang lên kế hoạch',
    )
  })

  it('explains what a trip needs before it can be confirmed', async () => {
    getTrip.mockResolvedValue({ ...TRIP, status: 'PLANNING' })
    changeStatus.mockRejectedValue({
      status: 409,
      message: 'x',
      code: 'CONFIRM_REQUIREMENTS',
    })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Xác nhận' }))

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Cần đặt ngày và ít nhất một hoạt động',
    )
  })

  it('reloads when someone else changed the trip first', async () => {
    getTrip
      .mockResolvedValueOnce(TRIP)
      .mockResolvedValueOnce({ ...TRIP, name: 'Tên mới của Minh', revision: 2 })
    changeStatus.mockRejectedValue({ status: 412, message: 'x', code: 'STALE_REVISION' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Lên kế hoạch' }))

    expect(await screen.findByRole('heading', { name: 'Tên mới của Minh' })).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toContain('Chuyến đi vừa được người khác sửa')
  })

  it('reports another failure of a status change', async () => {
    getTrip.mockResolvedValue(TRIP)
    changeStatus.mockRejectedValue({ status: 500, message: 'x' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Lên kế hoạch' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa đổi được trạng thái')
  })

  it('asks before cancelling the trip', async () => {
    getTrip.mockResolvedValue(TRIP)
    changeStatus.mockResolvedValue({ ...TRIP, status: 'CANCELLED', revision: 2 })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Huỷ chuyến đi' }))

    const dialog = await screen.findByRole('dialog', { name: 'Huỷ chuyến đi?' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Huỷ chuyến đi' }))

    await vi.waitFor(() => expect(changeStatus).toHaveBeenCalledWith('t1', 1, 'CANCELLED'))
    await vi.waitFor(() =>
      expect(screen.getByRole('status', { name: 'Trạng thái' }).textContent).toContain('Đã huỷ'),
    )
    expect(screen.queryByRole('dialog')).toBeNull()
    // Trip đã huỷ thì chỉ đọc: không còn nút sửa.
    expect(screen.queryByRole('button', { name: 'Sửa' })).toBeNull()
  })

  it('edits the details and the destinations', async () => {
    getTrip.mockResolvedValue(TRIP)
    getRegions.mockResolvedValue({
      provinces: [
        { code: 'DA_NANG', name: 'Đà Nẵng' },
        { code: 'HA_NOI', name: 'Hà Nội' },
      ],
      destinations: [{ code: 'HOI_AN', name: 'Hội An', provinceCode: 'DA_NANG' }],
    })
    updateTrip.mockResolvedValue({ ...TRIP, name: 'Hội An mới', revision: 2 })
    replaceDestinations.mockResolvedValue({
      ...TRIP,
      name: 'Hội An mới',
      revision: 3,
      destinations: [{ kind: 'DESTINATION', code: 'HOI_AN', name: 'Hội An' }],
    })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa' }))

    const dialog = await screen.findByRole('dialog', { name: 'Sửa chuyến đi' })
    fireEvent.change(within(dialog).getByLabelText('Tên chuyến đi'), {
      target: { value: 'Hội An mới' },
    })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Bỏ Đà Nẵng' }))
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }))

    expect(await screen.findByRole('heading', { name: 'Hội An mới' })).toBeTruthy()
    expect(updateTrip).toHaveBeenCalledWith(
      't1',
      1,
      expect.objectContaining({ name: 'Hội An mới', travelers: 4 }),
    )
    expect(replaceDestinations).toHaveBeenCalledWith('t1', 2, [
      { kind: 'DESTINATION', code: 'HOI_AN' },
    ])
    expect(screen.getByText('Hội An')).toBeTruthy()
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('skips the destination call when the list is unchanged', async () => {
    getTrip.mockResolvedValue(TRIP)
    getRegions.mockRejectedValue({ status: 503, message: 'x' })
    updateTrip.mockResolvedValue({ ...TRIP, name: 'Khác', revision: 2 })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa' }))
    const dialog = await screen.findByRole('dialog', { name: 'Sửa chuyến đi' })
    fireEvent.change(within(dialog).getByLabelText('Tên chuyến đi'), {
      target: { value: 'Khác' },
    })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }))

    expect(await screen.findByRole('heading', { name: 'Khác' })).toBeTruthy()
    expect(replaceDestinations).not.toHaveBeenCalled()
  })

  it('closes the edit dialog and reloads on a stale revision', async () => {
    getTrip
      .mockResolvedValueOnce(TRIP)
      .mockResolvedValueOnce({ ...TRIP, name: 'Bản của Minh', revision: 2 })
    getRegions.mockResolvedValue({ provinces: [], destinations: [] })
    updateTrip.mockRejectedValue({ status: 412, message: 'x', code: 'STALE_REVISION' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa' }))
    const dialog = await screen.findByRole('dialog', { name: 'Sửa chuyến đi' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }))

    expect(await screen.findByRole('heading', { name: 'Bản của Minh' })).toBeTruthy()
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(screen.getByRole('alert').textContent).toContain('Chuyến đi vừa được người khác sửa')
  })

  it('cancels editing', async () => {
    getTrip.mockResolvedValue(TRIP)
    getRegions.mockResolvedValue({ provinces: [], destinations: [] })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa' }))
    const dialog = await screen.findByRole('dialog', { name: 'Sửa chuyến đi' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Huỷ' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('deletes a draft after asking and goes back to the list', async () => {
    getTrip.mockResolvedValue(TRIP)
    deleteTrip.mockResolvedValue(undefined)
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Xoá' }))

    const dialog = await screen.findByRole('dialog', { name: 'Xoá chuyến đi?' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Xoá' }))

    expect(await screen.findByText('Danh sách chuyến đi')).toBeTruthy()
    expect(deleteTrip).toHaveBeenCalledWith('t1', 1)
  })

  it('reloads when the trip changed before deleting', async () => {
    getTrip.mockResolvedValueOnce(TRIP).mockResolvedValueOnce({ ...TRIP, revision: 4 })
    deleteTrip.mockRejectedValue({ status: 412, message: 'x', code: 'STALE_REVISION' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Xoá' }))
    const dialog = await screen.findByRole('dialog', { name: 'Xoá chuyến đi?' })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Xoá' }))

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Chuyến đi vừa được người khác sửa',
    )
    expect(getTrip).toHaveBeenCalledTimes(2)
  })

  it('offers no changes to a viewer and no delete outside draft or cancelled', async () => {
    getTrip.mockResolvedValue({ ...TRIP, myRole: 'VIEWER' })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })
    expect(screen.queryByRole('button', { name: 'Sửa' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Xoá' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Lên kế hoạch' })).toBeNull()
    cleanup()

    getTrip.mockResolvedValue({ ...TRIP, status: 'PLANNING', myRole: 'EDITOR' })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })
    expect(screen.getByRole('button', { name: 'Sửa' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Xoá' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Xác nhận' })).toBeNull()
  })

  /** TC-019 bước 3 phía FE: thêm việc tự do, Revision của Trip theo lịch trình. */
  it('adds an activity and keeps the trip revision in step', async () => {
    getTrip.mockResolvedValue(TRIP)
    addActivity.mockResolvedValue(WITH_LUNCH(2))
    updateActivity.mockResolvedValue({ ...WITH_LUNCH(3) })
    renderPage()
    const day1 = await screen.findByRole('region', { name: /^Ngày 1/ })
    fireEvent.click(within(day1).getByRole('button', { name: '+ Thêm hoạt động' }))
    const dialog = await screen.findByRole('dialog', { name: 'Thêm hoạt động' })
    fireEvent.click(within(dialog).getByLabelText('Việc tự do'))
    fireEvent.change(within(dialog).getByLabelText('Tên hoạt động'), {
      target: { value: 'Ăn trưa' },
    })
    fireEvent.change(within(dialog).getByLabelText('Bắt đầu'), { target: { value: '12:00' } })
    fireEvent.change(within(dialog).getByLabelText('Kết thúc'), { target: { value: '13:00' } })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Thêm' }))

    expect(await screen.findByText('12:00–13:00')).toBeTruthy()
    expect(addActivity).toHaveBeenCalledWith('t1', 1, {
      placeId: undefined,
      title: 'Ăn trưa',
      dayIndex: 1,
      startTime: '12:00',
      endTime: '13:00',
      note: null,
    })
    expect(screen.queryByRole('dialog')).toBeNull()

    // Lệnh kế tiếp dùng Revision mới (2) do lịch trình trả về.
    fireEvent.click(screen.getByRole('button', { name: 'Sửa Ăn trưa' }))
    const edit = await screen.findByRole('dialog', { name: 'Sửa hoạt động' })
    fireEvent.change(within(edit).getByLabelText('Ghi chú'), { target: { value: 'quán cũ' } })
    fireEvent.click(within(edit).getByRole('button', { name: 'Lưu' }))
    await waitFor(() =>
      expect(updateActivity).toHaveBeenCalledWith('t1', 2, 'a1', { note: 'quán cũ' }),
    )
  })

  it('removes an activity after asking', async () => {
    getTrip.mockResolvedValue(TRIP)
    getItinerary.mockResolvedValue(WITH_LUNCH(1))
    removeActivity.mockResolvedValue({ ...EMPTY, revision: 2 })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Xoá Ăn trưa' }))
    const dialog = await screen.findByRole('dialog', { name: 'Xoá hoạt động?' })
    expect(dialog.textContent).toContain('"Ăn trưa" sẽ bị xoá khỏi lịch trình.')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Xoá' }))
    await waitFor(() => expect(screen.queryByText('12:00–13:00')).toBeNull())
    expect(removeActivity).toHaveBeenCalledWith('t1', 1, 'a1')
  })

  it('reloads trip and itinerary when an activity write is stale', async () => {
    getTrip.mockResolvedValue(TRIP)
    getItinerary.mockResolvedValue(WITH_LUNCH(1))
    updateActivity.mockRejectedValue({ status: 412, message: 'x', code: 'STALE_REVISION' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa Ăn trưa' }))
    const edit = await screen.findByRole('dialog', { name: 'Sửa hoạt động' })
    fireEvent.change(within(edit).getByLabelText('Ngày'), { target: { value: '' } })
    fireEvent.click(within(edit).getByRole('button', { name: 'Lưu' }))

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Chuyến đi vừa được người khác sửa',
    )
    expect(updateActivity).toHaveBeenCalledWith('t1', 1, 'a1', { dayIndex: null })
    expect(getItinerary).toHaveBeenCalledTimes(2)
    expect(getTrip).toHaveBeenCalledTimes(2)
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('keeps the dialog open with the reason when the server refuses', async () => {
    getTrip.mockResolvedValue(TRIP)
    addActivity.mockRejectedValue({ status: 422, message: 'x', code: 'LIMIT_EXCEEDED' })
    renderPage()
    const loose = await screen.findByRole('region', { name: 'Chưa xếp lịch' })
    fireEvent.click(within(loose).getByRole('button', { name: '+ Thêm hoạt động' }))
    const dialog = await screen.findByRole('dialog', { name: 'Thêm hoạt động' })
    fireEvent.click(within(dialog).getByLabelText('Việc tự do'))
    fireEvent.change(within(dialog).getByLabelText('Tên hoạt động'), { target: { value: 'x' } })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Thêm' }))
    expect(await within(dialog).findByText('Lịch trình đã đủ 300 hoạt động.')).toBeTruthy()
    expect(addActivity).toHaveBeenCalledWith('t1', 1, expect.objectContaining({ dayIndex: null }))
    fireEvent.click(within(dialog).getByRole('button', { name: 'Huỷ' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('says when the itinerary cannot be loaded', async () => {
    getTrip.mockResolvedValue(TRIP)
    getItinerary.mockRejectedValue({ status: 503 })
    renderPage()
    expect(await screen.findByText('Không tải được lịch trình. Thử tải lại trang.')).toBeTruthy()
  })

  it('opens the versions, saves with the trip revision and restores', async () => {
    getTrip
      .mockResolvedValueOnce(TRIP)
      .mockResolvedValueOnce({ ...TRIP, revision: 4, name: 'Đã khôi phục' })
    listVersions.mockResolvedValue([
      {
        number: 1,
        kind: 'MANUAL',
        createdBy: {
          userId: 'u1',
          role: 'OWNER',
          displayName: 'Lan',
          username: 'lan',
          avatarUrl: null,
        },
        createdAt: '2027-01-01T00:00:00Z',
        activityCount: 1,
        latest: true,
      },
    ])
    saveVersion.mockResolvedValue({ version: {} as never, revision: 2 })
    restoreVersion.mockResolvedValue(WITH_LUNCH(4))
    renderPage()
    const toggle = await screen.findByRole('button', { name: 'Phiên bản' })
    expect(toggle.getAttribute('aria-expanded')).toBe('false')
    fireEvent.click(toggle)
    expect(toggle.getAttribute('aria-expanded')).toBe('true')
    await screen.findByText('Phiên bản 1')

    fireEvent.click(screen.getByRole('button', { name: 'Lưu phiên bản' }))
    await waitFor(() => expect(saveVersion).toHaveBeenCalledWith('t1', 1, undefined))
    await waitFor(() => expect(listVersions).toHaveBeenCalledTimes(2))
    fireEvent.click(screen.getByRole('button', { name: 'Khôi phục phiên bản 1' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Khôi phục' }))

    await waitFor(() => expect(restoreVersion).toHaveBeenCalledWith('t1', 2, 1))
    expect(await screen.findByText('Ăn trưa')).toBeTruthy()
    expect(await screen.findByRole('heading', { name: 'Đã khôi phục' })).toBeTruthy()

    fireEvent.click(toggle)
    expect(screen.queryByRole('region', { name: 'Phiên bản lịch trình' })).toBeNull()
  })

  it('reloads everything when a version write is stale', async () => {
    getTrip.mockResolvedValue(TRIP)
    listVersions.mockResolvedValue([])
    saveVersion.mockRejectedValue({ status: 412, message: 'x', code: 'STALE_REVISION' })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Phiên bản' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Lưu phiên bản' }))
    await waitFor(() => expect(getTrip).toHaveBeenCalledTimes(2))
    expect(getItinerary).toHaveBeenCalledTimes(2)
  })

  it('copies the trip and opens the copy', async () => {
    getTrip
      .mockResolvedValueOnce(TRIP)
      .mockResolvedValue({ ...TRIP, id: 't2', name: 'Hội An 2 ngày (bản sao)' })
    getItinerary.mockResolvedValue(EMPTY)
    vi.mocked(tripService.copyTrip).mockResolvedValue({ ...TRIP, id: 't2' })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    fireEvent.click(screen.getByRole('button', { name: 'Sao chép' }))

    expect(await screen.findByRole('heading', { name: 'Hội An 2 ngày (bản sao)' })).toBeTruthy()
    expect(tripService.copyTrip).toHaveBeenCalledWith('t1')
    expect(getTrip).toHaveBeenLastCalledWith('t2')
  })

  it('says when the copy fails', async () => {
    getTrip.mockResolvedValue({ ...TRIP, myRole: 'VIEWER', status: 'COMPLETED' })
    getItinerary.mockResolvedValue(EMPTY)
    vi.mocked(tripService.copyTrip).mockRejectedValue({ status: 503, message: 'x' })
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    fireEvent.click(screen.getByRole('button', { name: 'Sao chép' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Chưa sao chép được chuyến đi')
  })

  it('shows the cover photo with its attribution', async () => {
    getTrip.mockResolvedValue({
      ...TRIP,
      cover: {
        thumbnailUrl: 'https://cdn/t.jpg',
        displayUrl: 'https://cdn/d.jpg',
        author: 'Nguyễn A',
        license: 'CC BY-SA 4.0',
        licenseUrl: null,
        sourceUrl: 'https://commons/x',
      },
    })
    getItinerary.mockResolvedValue(EMPTY)
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })

    const figure = screen.getByRole('figure', { name: /Ảnh bìa/ })
    expect(figure.querySelector('img')?.getAttribute('src')).toBe('https://cdn/d.jpg')
    expect(figure.textContent).toContain('Ảnh: Nguyễn A, CC BY-SA 4.0')
    expect(within(figure).getByRole('link', { name: 'Nguồn ảnh' }).getAttribute('href')).toBe(
      'https://commons/x',
    )
  })

  it('has no cover figure without a photo', async () => {
    getTrip.mockResolvedValue(TRIP)
    getItinerary.mockResolvedValue(EMPTY)
    renderPage()
    await screen.findByRole('heading', { name: 'Hội An 2 ngày' })
    expect(screen.queryByRole('figure')).toBeNull()
  })
})
