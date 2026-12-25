export const PATHS = {
  home: '/',
  profile: '/profile',
  preferences: '/preferences',
  aiConsent: '/ai-consent',
  activity: '/activity',
  friends: '/friends',
  sentRequests: '/friends/sent',
  allFriends: '/friends/all',
  followers: '/friends/followers',
  following: '/friends/following',
  blocked: '/friends/blocked',
  notifications: '/notifications',
  people: '/people',
  publicProfile: '/u/:username',
  messages: '/messages',
  conversation: '/messages/:conversationId',
  post: '/posts/:postId',
  hashtag: '/hashtag/:tag',
  adminUsers: '/admin/users',
  authCallback: '/auth/callback',
} as const

export const publicProfilePath = (username: string) => `/u/${encodeURIComponent(username)}`
export const conversationPath = (id: string) => `/messages/${encodeURIComponent(id)}`
export const postPath = (id: string) => `/posts/${encodeURIComponent(id)}`
export const hashtagPath = (tag: string) => `/hashtag/${encodeURIComponent(tag)}`
