import type { ActivityView, ItineraryView } from '@/types/trip'
import { encodePolyline } from '@/utils/polyline'

const base = {
  warnings: [],
  note: null,
  dayIndex: 1,
} satisfies Partial<ActivityView>

function place(
  id: string,
  title: string,
  position: number,
  startTime: string | null,
  endTime: string | null,
  at: [number, number],
  dayIndex = 1,
): ActivityView {
  return {
    ...base,
    id,
    kind: 'PLACE',
    title,
    position,
    startTime,
    endTime,
    dayIndex,
    place: {
      id: `place-${id}`,
      name: title,
      categories: [],
      latitude: at[0],
      longitude: at[1],
      photo: null,
      missing: false,
    },
  }
}

const P1 = place('p1', 'P1', 0, '08:00', '09:30', [15.877, 108.326])
const LUNCH: ActivityView = {
  ...base,
  id: 'c1',
  kind: 'CUSTOM',
  title: 'Ăn trưa',
  place: null,
  position: 1,
  startTime: '12:00',
  endTime: '13:00',
}
const P2 = place('p2', 'P2', 2, '13:30', '15:00', [16.06, 108.22])
const P3 = place('p3', 'P3', 0, '05:30', '06:30', [16.1, 108.25], 2)
const P4 = place('p4', 'P4', 1, '07:00', '08:00', [16.12, 108.27], 2)
const W: ActivityView = {
  ...LUNCH,
  id: 'w',
  title: 'W',
  dayIndex: null,
  position: 0,
  startTime: null,
  endTime: null,
}

/** Dữ liệu cố định của TC-011 (06-testcases). */
export const TC011: ItineraryView = {
  revision: 5,
  days: [
    {
      index: 1,
      date: '2027-03-01',
      activities: [P1, LUNCH, P2],
      legs: [
        {
          fromActivityId: 'p1',
          toActivityId: 'p2',
          durationSeconds: 2220,
          distanceMeters: 31400,
          geometry: encodePolyline(
            [
              [15.877, 108.326],
              [15.95, 108.3],
              [16.06, 108.22],
            ],
            6,
          ),
          source: 'OSRM',
        },
      ],
      warningCount: 0,
    },
    {
      index: 2,
      date: '2027-03-02',
      activities: [P3, P4],
      legs: [
        {
          fromActivityId: 'p3',
          toActivityId: 'p4',
          durationSeconds: 600,
          distanceMeters: 3000,
          geometry: null,
          source: 'ESTIMATE',
        },
      ],
      warningCount: 0,
    },
    { index: 3, date: '2027-03-03', activities: [], legs: [], warningCount: 0 },
  ],
  unscheduled: [W],
  summary: { activityCount: 6, travelSeconds: 2820, travelMeters: 34400 },
}
