export const PATHS = {
  home: '/',
  explore: '/explore',
  placeDetail: '/places/:placeId',
  trips: '/trips',
  tripDetail: '/trips/:tripId',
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
  search: '/search',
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
export const tripPath = (id: string) => `/trips/${encodeURIComponent(id)}`
export const postPath = (id: string) => `/posts/${encodeURIComponent(id)}`
export const hashtagPath = (tag: string) => `/hashtag/${encodeURIComponent(tag)}`

export type SearchTab = 'all' | 'posts' | 'people' | 'tags'
/** Từ khoá và tab đặt sau dấu # để máy chủ không nhận chúng qua địa chỉ. */
export const searchPath = (q: string, tab: SearchTab = 'all') => {
  const hash = new URLSearchParams()
  if (q) hash.set('q', q)
  if (tab !== 'all') hash.set('tab', tab)
  return hash.size ? `${PATHS.search}#${hash}` : PATHS.search
}
