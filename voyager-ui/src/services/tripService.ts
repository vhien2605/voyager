import { http } from './http'
import type {
  ActivityInput,
  ActivityPatch,
  DestinationInput,
  ItineraryView,
  Regions,
  TripDetail,
  TripInput,
  TripPage,
  TripPatch,
  TripStatus,
  TripTab,
} from '@/types/trip'

const tripUrl = (id: string) => `/trips/${encodeURIComponent(id)}`
/** Khoá lạc quan (ADR-028): mọi lệnh ghi gửi Revision mà nó dựa vào. */
const ifMatch = (revision: number) => ({ headers: { 'If-Match': `"${revision}"` } })

/** trip-service qua gateway (ADR-035). Mọi Trip là riêng tư: cần đăng nhập. */
export const tripService = {
  listTrips: async (tab: TripTab, page: number) =>
    (await http.get<TripPage>('/trips', { params: { tab, page } })).data,
  getTrip: async (id: string) => (await http.get<TripDetail>(tripUrl(id))).data,
  createTrip: async (input: TripInput) => (await http.post<TripDetail>('/trips', input)).data,
  updateTrip: async (id: string, revision: number, patch: TripPatch) =>
    (await http.patch<TripDetail>(tripUrl(id), patch, ifMatch(revision))).data,
  replaceDestinations: async (id: string, revision: number, destinations: DestinationInput[]) =>
    (await http.put<TripDetail>(`${tripUrl(id)}/destinations`, { destinations }, ifMatch(revision)))
      .data,
  changeStatus: async (id: string, revision: number, target: TripStatus) =>
    (await http.post<TripDetail>(`${tripUrl(id)}/status`, { target }, ifMatch(revision))).data,
  deleteTrip: async (id: string, revision: number) => {
    await http.delete(tripUrl(id), ifMatch(revision))
  },
  getItinerary: async (id: string) =>
    (await http.get<ItineraryView>(`${tripUrl(id)}/itinerary`)).data,
  addActivity: async (id: string, revision: number, input: ActivityInput) =>
    (
      await http.post<ItineraryView>(
        `${tripUrl(id)}/itinerary/activities`,
        input,
        ifMatch(revision),
      )
    ).data,
  updateActivity: async (id: string, revision: number, activityId: string, patch: ActivityPatch) =>
    (
      await http.patch<ItineraryView>(
        `${tripUrl(id)}/itinerary/activities/${encodeURIComponent(activityId)}`,
        patch,
        ifMatch(revision),
      )
    ).data,
  removeActivity: async (id: string, revision: number, activityId: string) =>
    (
      await http.delete<ItineraryView>(
        `${tripUrl(id)}/itinerary/activities/${encodeURIComponent(activityId)}`,
        ifMatch(revision),
      )
    ).data,
  /** Danh mục vùng công khai của place-service, cho ô chọn điểm đến (ADR-030). */
  getRegions: async () => (await http.get<Regions>('/places/regions')).data,
}
