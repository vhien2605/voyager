/**
 * Hợp đồng của place-service (place-explore và place-ingest, `03-design.md`, bảng operation).
 */
import type { PlaceRatingSummary } from './review'

export type PlaceCategory =
  | 'ATTRACTION'
  | 'RESTAURANT'
  | 'CAFE'
  | 'BEACH'
  | 'CULTURE'
  | 'ENTERTAINMENT'
  | 'HOTEL'
  | 'NATURE'
  | 'MARKET'
  | 'VILLAGE'

/** Mã khu vực cũ (deprecated): API vẫn trả `area`, client mới dùng `province`/`destination`. */
export type PlaceArea = 'DA_NANG' | 'HOI_AN'

/** Nguồn dữ liệu của một Place; `OSM` thì phải hiện OSM Attribution (RULE-05). */
export type DataSource = 'GOOGLE' | 'OSM' | 'WIKIDATA'

/** Province hoặc Destination; `label` lấy từ API, FE không giữ bảng nhãn riêng. */
export interface RegionRef {
  code: string
  label: string
}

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
  /** null khi chưa có mô tả (Place nạp từ OSM). */
  description: string | null
  /** Deprecated: bằng `destination.code` nếu có, ngược lại `province.code`. */
  area: string
  province: RegionRef
  destination: RegionRef | null
  /** null khi chưa có địa chỉ. */
  address: string | null
  /** Chỉ http(s); null khi không có. */
  website: string | null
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
  dataSources: DataSource[]
  /** null khi chưa có đánh giá. */
  rating: PlaceRatingSummary | null
}

/** Một dòng của `GET /api/places`. */
export interface PlaceSummary {
  id: string
  name: string
  area: string
  province: RegionRef
  destination: RegionRef | null
  categories: PlaceCategory[]
  thumbnailUrl: string | null
  dataSources: DataSource[]
  /** null khi chưa có đánh giá. */
  rating: PlaceRatingSummary | null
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
  province?: string
  /** Chọn Destination thì không gửi `province` (FR-016). */
  destination?: string
  openNow?: boolean
  /** Chỉ giữ nơi đang hiện từ 4,0 sao. */
  minRating?: 4
  /** Vắng mặt là xếp theo tên. */
  sort?: 'RATING'
  page?: number
}

export interface FilterOption<Code extends string> {
  code: Code
  label: string
}

/** `GET /api/places/filters`. Mã lạ vẫn hiện được bằng `label`. */
export interface PlaceFilterOptions {
  categories: FilterOption<PlaceCategory>[]
  /** Deprecated, giữ tạm ở API. */
  areas?: FilterOption<PlaceArea>[]
  /** Province có ít nhất một Place, theo mã hành chính. */
  provinces: RegionRef[]
  destinations: (RegionRef & { province: string })[]
}
