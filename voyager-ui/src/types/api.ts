export interface ApiError {
  status: number
  message: string
}

export interface UserProfile {
  userId: string
  email: string
  displayName: string
  language: string
  currency: string
  consents: Record<string, boolean>
}
