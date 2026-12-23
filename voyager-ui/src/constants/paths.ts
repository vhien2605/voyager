export const PATHS = {
  home: '/',
  profile: '/profile',
  preferences: '/preferences',
  aiConsent: '/ai-consent',
  activity: '/activity',
  publicProfile: '/u/:username',
  adminUsers: '/admin/users',
  authCallback: '/auth/callback',
} as const

export const publicProfilePath = (username: string) => `/u/${encodeURIComponent(username)}`
