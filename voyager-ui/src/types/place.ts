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

/** Ảnh Google lấy lúc xem (ADR-006); `url` có hạn ngắn, không lưu. */
export interface ProviderPhoto {
  url: string
  widthPx: number
  heightPx: number
  /** Ghi công bắt buộc của Google; `uri` có thể trống. */
  attributions: { displayName: string; uri: string | null }[]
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
  /** Lặp lại trong query string; Place chỉ cần thuộc một trong các danh mục (FR-002). */
  categories?: PlaceCategory[]
  area?: PlaceArea
  openNow?: boolean
  page?: number
}

export interface FilterOption<Code extends string> {
  code: Code
  label: string
}

/** `GET /api/places/filters`. Mã lạ vẫn hiện được bằng `label`. */
export interface PlaceFilterOptions {
  categories: FilterOption<PlaceCategory>[]
  areas: FilterOption<PlaceArea>[]
}
