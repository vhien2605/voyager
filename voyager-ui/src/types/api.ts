export interface ApiError {
  status: number
  message: string
  /** Field bị từ chối khi status 400. */
  field?: string
}

export interface UserProfile {
  userId: string
  email: string
  displayName: string
  language: string
  currency: string
  consents: Record<string, boolean>
  bio: string | null
  location: string | null
  phone: string | null
  birthDate: string | null
  preferences: Preferences
  avatar: Avatar
}

export interface Avatar {
  status: 'NONE' | 'PROCESSING' | 'READY' | 'FAILED'
  url512: string | null
  url128: string | null
  error: string | null
}

export type RoleLevel = 'USER' | 'MODERATOR' | 'ADMIN' | 'SUPER_ADMIN'

export interface Account {
  userId: string
  email: string
  displayName: string
  roleLevel: RoleLevel
  locked: boolean
}

export interface AccountList {
  items: Account[]
  page: number
  size: number
  total: number
}

export interface ActivityList {
  items: { type: string; occurredAt: string }[]
  page: number
  size: number
  total: number
}

export interface Preferences {
  styles: string[]
  interests: string[]
  budgetMinor: number | null
  budgetCurrency: string | null
}

export type ProfileUpdate = Pick<
  UserProfile,
  'displayName' | 'bio' | 'location' | 'phone' | 'birthDate' | 'language' | 'currency'
>
