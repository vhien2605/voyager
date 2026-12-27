import { describe, expect, it } from 'vitest'
import type { ActivityView } from '@/types/trip'
import {
  formatVersionTime,
  activityCountLabel,
  activityPatch,
  formatDayHeading,
  formatDistance,
  formatDuration,
  formatTravelTime,
  legLabel,
  formatShortDay,
  warningLabel,
} from '@/utils/itineraryFormat'

const A: ActivityView = {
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
const same = { title: 'Cà phê', dayIndex: 1, startTime: '08:00', endTime: '09:00', note: 'muối' }

describe('itineraryFormat', () => {
  it('formats day headings and labels', () => {
    expect(formatDayHeading('2027-03-01')).toBe('Thứ Hai, 01/03')
    expect(formatShortDay('2027-03-07')).toBe('07/03')
    expect(activityCountLabel(3)).toBe('3 hoạt động')
    expect(warningLabel({ code: 'OVERLAP' })).toBe('Trùng giờ')
    expect(warningLabel({ code: 'TRAVEL_TIME', requiredMinutes: 25 })).toBe('Cần 25 phút di chuyển')
    expect(warningLabel({ code: 'MAYBE_CLOSED', openingToday: '07:00–17:00' })).toBe(
      'Có thể đóng cửa · 07:00–17:00',
    )
  })

  it('sends only what changed', () => {
    expect(activityPatch(A, same)).toEqual({})
    expect(activityPatch(A, { ...same, startTime: '10:00', endTime: '11:00' })).toEqual({
      startTime: '10:00',
      endTime: '11:00',
    })
    expect(activityPatch(A, { ...same, startTime: null, endTime: null })).toEqual({
      clearTime: true,
    })
    expect(activityPatch(A, { ...same, dayIndex: null, startTime: null, endTime: null })).toEqual({
      dayIndex: null,
    })
    expect(activityPatch(A, { ...same, dayIndex: 2, note: null, title: 'Trà' })).toEqual({
      dayIndex: 2,
      note: null,
      title: 'Trà',
    })
    const untimed = { ...A, dayIndex: null, startTime: null, endTime: null }
    expect(activityPatch(untimed, { ...same, startTime: null, endTime: null })).toEqual({
      dayIndex: 1,
    })
    const place = { ...A, kind: 'PLACE' as const }
    expect(activityPatch(place, { ...same, title: undefined })).toEqual({})
  })

  it('formats travel legs', () => {
    expect(formatTravelTime(2220)).toBe('37 phút')
    expect(formatTravelTime(2221)).toBe('38 phút')
    expect(formatTravelTime(3600)).toBe('1 giờ')
    expect(formatTravelTime(3900)).toBe('1 giờ 5 phút')
    expect(formatDuration(2220)).toBe('0h37')
    expect(formatDuration(3900)).toBe('1h05')
    expect(formatDistance(850)).toBe('850 m')
    expect(formatDistance(31400)).toBe('31,4 km')
    expect(formatDistance(5000)).toBe('5 km')
    const leg = {
      fromActivityId: 'a',
      toActivityId: 'b',
      durationSeconds: 2220,
      distanceMeters: 31400,
      geometry: null,
      source: 'OSRM' as const,
    }
    expect(legLabel(leg)).toBe('Di chuyển 37 phút · 31,4 km')
    expect(legLabel({ ...leg, source: 'ESTIMATE' })).toBe('Di chuyển 37 phút · 31,4 km (ước tính)')
  })

  it('formats a version time in Vietnam time', () => {
    expect(formatVersionTime('2027-01-01T20:04:00Z')).toBe('02/01/2027 03:04')
  })
})
