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
  /** Chỉ chủ chuyến đi nhận được. */
  pendingInvitations?: Invitation[]
}

/** Bạn bè có thể mời; tên trống khi user-service không trả được. */
export type InvitablePerson = Omit<TripMember, 'role'>

export type InviteRole = Exclude<TripRole, 'OWNER'>

export interface Invitation {
  id: string
  userId: string
  role: InviteRole
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'CANCELLED'
  createdAt: string
  invitee: TripMember
}

/** Lời mời gửi tới chính mình. */
export interface InvitationForMe {
  id: string
  role: InviteRole
  createdAt: string
  trip: { id: string; name: string }
  owner: TripMember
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

/** Itinerary Warning: không chặn lưu (RULE-11). */
export interface ActivityWarning {
  code: 'OVERLAP' | 'TRAVEL_TIME' | 'MAYBE_CLOSED'
  requiredMinutes?: number
  openingToday?: string
}

export interface ActivityPlace {
  id: string
  name: string
  categories: string[]
  latitude: number | null
  longitude: number | null
  photo: TripPhoto | null
  /** Place không còn trong danh mục; vẫn hiện từ bản sao. */
  missing: boolean
}

export interface ActivityView {
  id: string
  kind: 'PLACE' | 'CUSTOM'
  title: string
  place: ActivityPlace | null
  dayIndex: number | null
  position: number
  /** "HH:mm"; cùng có hoặc cùng vắng. */
  startTime: string | null
  endTime: string | null
  note: string | null
  warnings: ActivityWarning[]
}

export interface TravelLeg {
  fromActivityId: string
  toActivityId: string
  durationSeconds: number
  distanceMeters: number
  geometry: string | null
  source: 'OSRM' | 'ESTIMATE'
}

export interface ItineraryDay {
  index: number
  date: string
  activities: ActivityView[]
  legs: TravelLeg[]
  warningCount: number
}

/** `GET /api/trips/{id}/itinerary`; `revision` là Revision của Trip. */
export interface ItineraryView {
  revision: number
  days: ItineraryDay[]
  unscheduled: ActivityView[]
  summary: { activityCount: number; travelSeconds: number; travelMeters: number }
}

/** Đúng một trong `placeId` và `title`; `dayIndex` null là chưa xếp lịch. */
export interface ActivityInput {
  placeId?: string
  title?: string
  dayIndex: number | null
  startTime?: string
  endTime?: string
  note?: string | null
}

/** Chỉ khoá có mặt được đổi; `dayIndex: null` là đưa về chưa xếp lịch. */
export interface ActivityPatch {
  dayIndex?: number | null
  position?: number
  startTime?: string
  endTime?: string
  clearTime?: boolean
  note?: string | null
  title?: string
}

export type VersionKind = 'MANUAL' | 'BEFORE_RESTORE'

/** Một Itinerary Version (FR-014); `latest` là bản có số lớn nhất. */
export interface VersionSummary {
  number: number
  kind: VersionKind
  note?: string
  /** `role` là vai trò hiện tại; `null` khi người tạo đã rời chuyến đi. */
  createdBy: Omit<TripMember, 'role'> & { role: TripRole | null }
  createdAt: string
  activityCount: number
  latest: boolean
}
