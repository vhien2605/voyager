import { http } from './http'
import type { Regions, TripDetail, TripInput, TripPage, TripTab } from '@/types/trip'

const tripUrl = (id: string) => `/trips/${encodeURIComponent(id)}`

/** trip-service qua gateway (ADR-035). Mọi Trip là riêng tư: cần đăng nhập. */
export const tripService = {
  listTrips: async (tab: TripTab, page: number) =>
    (await http.get<TripPage>('/trips', { params: { tab, page } })).data,
  getTrip: async (id: string) => (await http.get<TripDetail>(tripUrl(id))).data,
  createTrip: async (input: TripInput) => (await http.post<TripDetail>('/trips', input)).data,
  /** Danh mục vùng công khai của place-service, cho ô chọn điểm đến (ADR-030). */
  getRegions: async () => (await http.get<Regions>('/places/regions')).data,
}
