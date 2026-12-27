import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { VersionPanel } from '@/components/trip/VersionPanel'
import { tripService } from '@/services/tripService'
import type { ItineraryView, VersionSummary } from '@/types/trip'

vi.mock('@/services/tripService', () => ({
  tripService: {
    listVersions: vi.fn(),
    saveVersion: vi.fn(),
    previewVersion: vi.fn(),
    restoreVersion: vi.fn(),
  },
}))

const listVersions = vi.mocked(tripService.listVersions)
const saveVersion = vi.mocked(tripService.saveVersion)
const previewVersion = vi.mocked(tripService.previewVersion)
const restoreVersion = vi.mocked(tripService.restoreVersion)

const member = {
  userId: 'u1',
  role: 'OWNER' as const,
  displayName: 'Lan',
  username: null,
  avatarUrl: null,
}
const V2: VersionSummary = {
  number: 2,
  kind: 'BEFORE_RESTORE',
  createdBy: member,
  createdAt: '2027-01-02T03:04:00Z',
  activityCount: 3,
  latest: true,
}
const V1: VersionSummary = {
  number: 1,
  kind: 'MANUAL',
  note: 'bản đầu',
  createdBy: { ...member, displayName: null },
  createdAt: '2027-01-01T03:04:00Z',
  activityCount: 1,
  latest: false,
}
const VIEW: ItineraryView = {
  revision: 7,
  days: [
    {
      index: 1,
      date: '2027-03-01',
      activities: [
        {
          id: 'a',
          kind: 'CUSTOM',
          title: 'Ăn sáng',
          place: null,
          dayIndex: 1,
          position: 0,
          startTime: '07:00',
          endTime: '08:00',
          note: null,
          warnings: [],
        },
      ],
      legs: [],
      warningCount: 0,
    },
  ],
  unscheduled: [],
  summary: { activityCount: 1, travelSeconds: 0, travelMeters: 0 },
}

function renderPanel(canEdit = true) {
  const handlers = { onSaved: vi.fn(), onRestored: vi.fn(), onStale: vi.fn() }
  render(<VersionPanel tripId="t1" revision={5} canEdit={canEdit} {...handlers} />)
  return handlers
}

/** FR-014 phía FE: danh sách, lưu, xem trước, khôi phục. */
describe('VersionPanel', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    listVersions.mockResolvedValue([V2, V1])
  })
  afterEach(cleanup)

  it('lists versions newest first with kind, note, author and count', async () => {
    renderPanel()
    const items = await screen.findAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(items[0].textContent).toContain('Phiên bản 2')
    expect(items[0].textContent).toContain('Mới nhất')
    expect(items[0].textContent).toContain('Tự lưu trước khi khôi phục')
    expect(items[0].textContent).toContain('3 hoạt động')
    expect(items[0].textContent).toContain('Lan')
    expect(items[1].textContent).toContain('bản đầu')
    expect(items[1].textContent).not.toContain('Mới nhất')
    expect(listVersions).toHaveBeenCalledWith('t1')
  })

  it('says when there is no version yet', async () => {
    listVersions.mockResolvedValue([])
    renderPanel()
    expect(await screen.findByText('Chưa có phiên bản nào.')).toBeTruthy()
  })

  it('reports a failed load', async () => {
    listVersions.mockRejectedValue({ status: 503, message: 'x' })
    renderPanel()
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Không tải được danh sách phiên bản',
    )
  })

  it('saves with the note and the revision, then reloads the list', async () => {
    saveVersion.mockResolvedValue({ version: { ...V2, number: 3, kind: 'MANUAL' }, revision: 6 })
    const { onSaved } = renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.change(screen.getByLabelText('Ghi chú phiên bản'), {
      target: { value: 'trước khi đổi' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Lưu phiên bản' }))
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(6))
    expect(saveVersion).toHaveBeenCalledWith('t1', 5, 'trước khi đổi')
    expect(listVersions).toHaveBeenCalledTimes(2)
    expect((screen.getByLabelText('Ghi chú phiên bản') as HTMLInputElement).value).toBe('')
    expect((screen.getByLabelText('Ghi chú phiên bản') as HTMLInputElement).maxLength).toBe(200)
  })

  it('hands a stale save to the page and reports other failures', async () => {
    saveVersion.mockRejectedValueOnce({ status: 412, message: 'x', code: 'STALE_REVISION' })
    const { onStale, onSaved } = renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.click(screen.getByRole('button', { name: 'Lưu phiên bản' }))
    await waitFor(() => expect(onStale).toHaveBeenCalled())
    expect(saveVersion).toHaveBeenCalledWith('t1', 5, undefined)

    saveVersion.mockRejectedValueOnce({ status: 503, message: 'x' })
    fireEvent.click(screen.getByRole('button', { name: 'Lưu phiên bản' }))
    expect((await screen.findByRole('alert')).textContent).toContain('Chưa lưu được phiên bản')
    expect(onSaved).not.toHaveBeenCalled()
  })

  it('previews a version read-only', async () => {
    previewVersion.mockResolvedValue(VIEW)
    renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.click(screen.getByRole('button', { name: 'Xem phiên bản 1' }))
    const dialog = await screen.findByRole('dialog', { name: 'Phiên bản 1' })
    expect(within(dialog).getByText('Ăn sáng')).toBeTruthy()
    expect(within(dialog).queryByRole('button', { name: /^Kéo / })).toBeNull()
    expect(previewVersion).toHaveBeenCalledWith('t1', 1)
    fireEvent.click(within(dialog).getByRole('button', { name: 'Đóng' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('restores after confirmation and returns the new itinerary', async () => {
    restoreVersion.mockResolvedValue(VIEW)
    const { onRestored } = renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.click(screen.getByRole('button', { name: 'Khôi phục phiên bản 1' }))
    const dialog = screen.getByRole('dialog', { name: 'Khôi phục phiên bản 1?' })
    expect(dialog.textContent).toContain('tự lưu')
    fireEvent.click(within(dialog).getByRole('button', { name: 'Khôi phục' }))
    await waitFor(() => expect(onRestored).toHaveBeenCalledWith(VIEW))
    expect(restoreVersion).toHaveBeenCalledWith('t1', 5, 1)
    expect(listVersions).toHaveBeenCalledTimes(2)
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('explains a version in an unsupported format and a stale restore', async () => {
    restoreVersion.mockRejectedValueOnce({ status: 409, message: 'x', code: 'VERSION_UNSUPPORTED' })
    const { onStale, onRestored } = renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.click(screen.getByRole('button', { name: 'Khôi phục phiên bản 1' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Khôi phục' }))
    expect((await screen.findByRole('alert')).textContent).toContain('định dạng cũ')

    restoreVersion.mockRejectedValueOnce({ status: 412, message: 'x', code: 'STALE_REVISION' })
    fireEvent.click(screen.getByRole('button', { name: 'Khôi phục phiên bản 1' }))
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Khôi phục' }))
    await waitFor(() => expect(onStale).toHaveBeenCalled())
    expect(onRestored).not.toHaveBeenCalled()
  })

  it('reports a preview that cannot be read', async () => {
    previewVersion.mockRejectedValue({ status: 409, message: 'x', code: 'VERSION_UNSUPPORTED' })
    renderPanel()
    await screen.findAllByRole('listitem')
    fireEvent.click(screen.getByRole('button', { name: 'Xem phiên bản 1' }))
    expect((await screen.findByRole('alert')).textContent).toContain('định dạng cũ')
  })

  it('lets a viewer only list and preview', async () => {
    renderPanel(false)
    await screen.findAllByRole('listitem')
    expect(screen.queryByRole('button', { name: 'Lưu phiên bản' })).toBeNull()
    expect(screen.queryByLabelText('Ghi chú phiên bản')).toBeNull()
    expect(screen.queryByRole('button', { name: /^Khôi phục/ })).toBeNull()
    expect(screen.getByRole('button', { name: 'Xem phiên bản 2' })).toBeTruthy()
  })
})
