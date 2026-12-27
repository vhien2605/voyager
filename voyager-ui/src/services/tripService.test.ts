import { beforeEach, describe, expect, it, vi } from 'vitest'
import { http } from '@/services/http'
import { tripService } from '@/services/tripService'
import type { TripInput } from '@/types/trip'

vi.mock('@/services/http', () => ({
  http: { get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

const get = vi.mocked(http.get)
const post = vi.mocked(http.post)
const patch = vi.mocked(http.patch)
const put = vi.mocked(http.put)
const del = vi.mocked(http.delete)
const ifMatch = (revision: number) => ({ headers: { 'If-Match': `"${revision}"` } })

describe('tripService', () => {
  beforeEach(() => vi.resetAllMocks())

  it('lists one tab of trips by page', async () => {
    get.mockResolvedValue({ data: { items: [], page: 2, size: 20, total: 0 } })

    const page = await tripService.listTrips('HISTORY', 2)

    expect(get).toHaveBeenCalledWith('/trips', { params: { tab: 'HISTORY', page: 2 } })
    expect(page.page).toBe(2)
  })

  it('reads one trip by an encoded id', async () => {
    get.mockResolvedValue({ data: { id: 'a/b', name: 'Hội An 2 ngày' } })

    const trip = await tripService.getTrip('a/b')

    expect(get).toHaveBeenCalledWith('/trips/a%2Fb')
    expect(trip.name).toBe('Hội An 2 ngày')
  })

  it('creates a trip from the form input', async () => {
    const input: TripInput = {
      name: 'Hội An 2 ngày',
      description: null,
      startDate: '2027-01-26',
      endDate: '2027-01-27',
      travelers: 2,
      budgetVnd: null,
      goals: ['CULTURE'],
      goalNote: null,
      destinations: [{ kind: 'DESTINATION', code: 'HOI_AN' }],
    }
    post.mockResolvedValue({ data: { id: 't1', ...input } })

    const trip = await tripService.createTrip(input)

    expect(post).toHaveBeenCalledWith('/trips', input)
    expect(trip.id).toBe('t1')
  })

  it('reads every province and destination from the place catalogue', async () => {
    const regions = { provinces: [{ code: 'DA_NANG', name: 'Đà Nẵng' }], destinations: [] }
    get.mockResolvedValue({ data: regions })

    expect(await tripService.getRegions()).toEqual(regions)
    expect(get).toHaveBeenCalledWith('/places/regions')
  })

  it('sends every write with the revision it was based on', async () => {
    patch.mockResolvedValue({ data: { id: 't1', revision: 4 } })
    put.mockResolvedValue({ data: { id: 't1', revision: 5 } })
    post.mockResolvedValue({ data: { id: 't1', revision: 6 } })
    del.mockResolvedValue({ data: null })
    const details = {
      name: 'A',
      description: null,
      startDate: null,
      endDate: null,
      travelers: 1,
      budgetVnd: null,
      goals: [],
      goalNote: null,
    }

    expect((await tripService.updateTrip('t1', 3, details)).revision).toBe(4)
    expect(patch).toHaveBeenCalledWith('/trips/t1', details, ifMatch(3))
    await tripService.replaceDestinations('t1', 4, [{ kind: 'PROVINCE', code: 'DA_NANG' }])
    expect(put).toHaveBeenCalledWith(
      '/trips/t1/destinations',
      { destinations: [{ kind: 'PROVINCE', code: 'DA_NANG' }] },
      ifMatch(4),
    )
    await tripService.changeStatus('t1', 5, 'PLANNING')
    expect(post).toHaveBeenCalledWith('/trips/t1/status', { target: 'PLANNING' }, ifMatch(5))
    await tripService.deleteTrip('t1', 6)
    expect(del).toHaveBeenCalledWith('/trips/t1', ifMatch(6))
  })

  it('reads and writes the itinerary with the trip revision', async () => {
    const view = { revision: 2 }
    get.mockResolvedValue({ data: view })
    post.mockResolvedValue({ data: view })
    patch.mockResolvedValue({ data: view })
    del.mockResolvedValue({ data: view })

    expect(await tripService.getItinerary('t1')).toBe(view)
    expect(get).toHaveBeenCalledWith('/trips/t1/itinerary')
    const input = { title: 'Ăn trưa', dayIndex: 1 }
    expect(await tripService.addActivity('t1', 1, input)).toBe(view)
    expect(post).toHaveBeenCalledWith('/trips/t1/itinerary/activities', input, ifMatch(1))
    expect(await tripService.updateActivity('t1', 2, 'a/1', { position: 0 })).toBe(view)
    expect(patch).toHaveBeenCalledWith(
      '/trips/t1/itinerary/activities/a%2F1',
      { position: 0 },
      ifMatch(2),
    )
    expect(await tripService.removeActivity('t1', 3, 'a1')).toBe(view)
    expect(del).toHaveBeenCalledWith('/trips/t1/itinerary/activities/a1', ifMatch(3))
  })

  it('lists, saves, previews and restores itinerary versions', async () => {
    const view = { revision: 9 }
    const version = { number: 3 }
    get.mockResolvedValueOnce({ data: [version] }).mockResolvedValueOnce({ data: view })
    post
      .mockResolvedValueOnce({ data: version, headers: { etag: '"8"' } })
      .mockResolvedValueOnce({ data: view })

    expect(await tripService.listVersions('t1')).toEqual([version])
    expect(get).toHaveBeenCalledWith('/trips/t1/itinerary/versions')
    expect(await tripService.saveVersion('t1', 7, 'ghi chú')).toEqual({ version, revision: 8 })
    expect(post).toHaveBeenCalledWith(
      '/trips/t1/itinerary/versions',
      { note: 'ghi chú' },
      ifMatch(7),
    )
    expect(await tripService.previewVersion('t1', 3)).toBe(view)
    expect(get).toHaveBeenLastCalledWith('/trips/t1/itinerary/versions/3')
    expect(await tripService.restoreVersion('t1', 8, 3)).toBe(view)
    expect(post).toHaveBeenLastCalledWith(
      '/trips/t1/itinerary/versions/3/restore',
      undefined,
      ifMatch(8),
    )
  })

  it('calls the member and invitation endpoints', async () => {
    get.mockResolvedValueOnce({ data: ['friend'] }).mockResolvedValueOnce({ data: ['mine'] })
    post
      .mockResolvedValueOnce({ data: ['inv'] })
      .mockResolvedValueOnce({ data: { id: 't1' } })
      .mockResolvedValueOnce({ data: undefined })
    patch.mockResolvedValueOnce({ data: ['member'] })
    del.mockResolvedValue({ data: undefined })

    expect(await tripService.invitableFriends('t1')).toEqual(['friend'])
    expect(get).toHaveBeenLastCalledWith('/trips/t1/invitable-friends')
    expect(await tripService.invite('t1', ['u1'], 'EDITOR')).toEqual(['inv'])
    expect(post).toHaveBeenLastCalledWith('/trips/t1/invitations', {
      userIds: ['u1'],
      role: 'EDITOR',
    })
    await tripService.cancelInvitation('t1', 'i1')
    expect(del).toHaveBeenLastCalledWith('/trips/t1/invitations/i1')
    expect(await tripService.changeMemberRole('t1', 'u1', 'VIEWER')).toEqual(['member'])
    expect(patch).toHaveBeenLastCalledWith('/trips/t1/members/u1', { role: 'VIEWER' })
    await tripService.removeMember('t1', 'u1')
    expect(del).toHaveBeenLastCalledWith('/trips/t1/members/u1')
    expect(await tripService.myInvitations()).toEqual(['mine'])
    expect(get).toHaveBeenLastCalledWith('/trip-invitations')
    expect(await tripService.acceptInvitation('i/1')).toEqual({ id: 't1' })
    expect(post).toHaveBeenLastCalledWith('/trip-invitations/i%2F1/accept')
    await tripService.declineInvitation('i1')
    expect(post).toHaveBeenLastCalledWith('/trip-invitations/i1/decline')
  })

  it('copies a trip', async () => {
    post.mockResolvedValueOnce({ data: { id: 't2' } })
    expect(await tripService.copyTrip('t/1')).toEqual({ id: 't2' })
    expect(post).toHaveBeenLastCalledWith('/trips/t%2F1/copy')
  })
})
