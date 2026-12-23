export const PATHS = {
  home: '/',
  profile: '/profile',
  preferences: '/preferences',
  aiConsent: '/ai-consent',
  activity: '/activity',
  friends: '/friends',
  sentRequests: '/friends/sent',
  people: '/people',
  publicProfile: '/u/:username',
  adminUsers: '/admin/users',
  authCallback: '/auth/callback',
} as const

export const publicProfilePath = (username: string) => `/u/${encodeURIComponent(username)}`
