/** Hợp đồng `/api/trips/**` của trip-service (03-design, bảng Interfaces). */
export type TripStatus =
  'DRAFT' | 'PLANNING' | 'CONFIRMED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'
export type TripRole = 'OWNER' | 'EDITOR' | 'VIEWER'
export type TripTab = 'ALL' | 'PLANNING' | 'CONFIRMED' | 'HISTORY' | 'CANCELLED'
export type TripGoal =
  'RELAXATION' | 'FOOD' | 'ADVENTURE' | 'CULTURE' | 'NATURE' | 'SHOPPING' | 'FAMILY' | 'PHOTOGRAPHY'
export type DestinationKind = 'PROVINCE' | 'DESTINATION'

export interface DestinationInput {
  kind: DestinationKind
  code: string
}

export interface TripDestination extends DestinationInput {
  name: string
}

export interface TripPhoto {
  thumbnailUrl: string
  displayUrl: string
  author: string
  license: string
  licenseUrl: string | null
  sourceUrl: string
}

export interface TripCard {
  id: string
  name: string
  status: TripStatus
  startDate: string | null
  endDate: string | null
  destinations: TripDestination[]
  activityCount: number
  budgetVnd: number | null
  myRole: TripRole
  cover: TripPhoto | null
  updatedAt: string
}

export interface TripMember {
  userId: string
  role: TripRole
  displayName: string | null
  username: string | null
  avatarUrl: string | null
}

export interface TripDetail extends TripCard {
  description: string | null
  travelers: number
  goals: TripGoal[]
  goalNote: string | null
  revision: number
  members: TripMember[]
  dayCount: number
}

export interface TripPage {
  items: TripCard[]
  page: number
  size: number
  total: number
}

/** Thân `PATCH`: mọi trường của TripInput trừ điểm đến; `null` là xoá. */
export type TripPatch = Omit<TripInput, 'destinations'>

export interface TripInput {
  name: string
  description: string | null
  startDate: string | null
  endDate: string | null
  travelers: number
  budgetVnd: number | null
  goals: TripGoal[]
  goalNote: string | null
  destinations: DestinationInput[]
}

/** `GET /api/places/regions` của place-service (ADR-030). */
export interface Regions {
  provinces: { code: string; name: string }[]
  destinations: { code: string; name: string; provinceCode: string }[]
}
