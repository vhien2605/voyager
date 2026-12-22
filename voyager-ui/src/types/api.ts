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
