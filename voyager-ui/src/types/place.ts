/** Hợp đồng của place-service (docs/features/place-explore/03-design.md, bảng operation). */
export type PlaceCategory =
  'ATTRACTION' | 'RESTAURANT' | 'CAFE' | 'BEACH' | 'CULTURE' | 'ENTERTAINMENT' | 'HOTEL'

export type PlaceArea = 'DA_NANG' | 'HOI_AN'

export interface OpeningPeriod {
  /** "HH:mm"; null khi allDay. closes < opens là khoảng qua nửa đêm. */
  opens: string | null
  closes: string | null
  allDay: boolean
}

export interface OpeningDay {
  /** 1 là thứ Hai, 7 là Chủ nhật. */
  dayOfWeek: number
  periods: OpeningPeriod[]
}

export interface PlacePhoto {
  thumbnailUrl: string
  displayUrl: string
  author: string
  /** Mã SPDX, ví dụ CC-BY-SA-4.0. */
  license: string
  licenseUrl: string
  sourceUrl: string
  source: string
}

export interface PlaceDetail {
  id: string
  name: string
  description: string
  area: PlaceArea
  address: string
  categories: PlaceCategory[]
  latitude: number | null
  longitude: number | null
  openingHours: { known: boolean; days: OpeningDay[] }
  ticketPrice: { minVnd: number; maxVnd: number; note: string | null } | null
  suggestedDurationMinutes: number | null
  photos: PlacePhoto[]
  /** YYYY-MM-DD */
  dataUpdatedOn: string
  providerPhotosAvailable: boolean
}

/** Một dòng của `GET /api/places`. */
export interface PlaceSummary {
  id: string
  name: string
  area: PlaceArea
  categories: PlaceCategory[]
  thumbnailUrl: string | null
}

export interface PlacePage {
  items: PlaceSummary[]
  page: number
  size: number
  total: number
}

export interface PlaceSearch {
  q?: string
  page?: number
}
