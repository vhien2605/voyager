export interface ApiError {
  status: number
  message: string
  /** Field bị từ chối khi status 400. */
  field?: string
  /** Mã lỗi nghiệp vụ, ví dụ USERNAME_TAKEN. */
  code?: string
  /** Thời điểm thử lại được, ISO 8601. */
  availableAt?: string
  retryAt?: string
  /** Các file kho ảnh chưa có, với mã UPLOAD_MISSING. */
  attachmentIds?: string[]
  /** Những người làm yêu cầu về nhóm bị từ chối: NOT_MESSAGEABLE, ALREADY_MEMBER. */
  userIds?: string[]
  /** Lỗi theo trường của trip-service (400 `VALIDATION`). */
  errors?: { field: string; code: string }[]
  /** Revision hiện tại khi 412 `STALE_REVISION` (trip-service). */
  currentRevision?: number
}

export type Visibility = 'MEMBERS' | 'FRIENDS' | 'ONLY_ME'

export interface UserProfile {
  userId: string
  username: string
  usernameChangeableAt: string | null
  email: string
  displayName: string
  language: string
  currency: string
  consents: Record<string, boolean>
  bio: string | null
  location: string | null
  phone: string | null
  birthDate: string | null
  visibility: Visibility
  version: number
  preferences: ProfilePreferences
  avatar: Avatar
}

export type Relationship = 'SELF' | 'NONE' | 'OUTGOING' | 'INCOMING' | 'FRIENDS'

/** Hồ sơ của một User theo quyền của người xem. */
export interface PublicProfile {
  userId: string
  username: string
  displayName: string
  avatar: Pick<Avatar, 'url512' | 'url128'>
  relationship: Relationship
  following: boolean
  bio?: string
  location?: string
  /** Vắng mặt nghĩa là chủ hồ sơ không cho người xem thấy phần chi tiết. */
  styles?: string[]
  interests?: string[]
}

export type Person = Pick<
  PublicProfile,
  'userId' | 'username' | 'displayName' | 'avatar' | 'relationship'
>

export type ConnectionKind = 'friends' | 'followers' | 'following'

export interface PeopleList {
  items: Person[]
  total: number
}

/** Người đang chặn lại mình chỉ còn `userId`; tên, @username và ảnh trống. */
export type BlockedPerson = Omit<Person, 'username' | 'displayName'> & {
  username: string | null
  displayName: string | null
}

export interface BlockedList {
  items: BlockedPerson[]
  total: number
}

export interface PeoplePage {
  items: Person[]
  hasNext: boolean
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

/** Sở thích trong hồ sơ; hai cờ sau có API ghi riêng. */
export interface ProfilePreferences extends Preferences {
  personalized: boolean
  inviteDismissed: boolean
}

export interface Preferences {
  styles: string[]
  interests: string[]
  budgetMinor: number | null
  budgetCurrency: string | null
}

export type ProfileUpdate = Pick<
  UserProfile,
  'displayName' | 'bio' | 'location' | 'phone' | 'birthDate' | 'language' | 'currency' | 'version'
>

export type NotificationKind =
  | 'FRIEND_REQUEST'
  | 'FRIEND_ACCEPTED'
  | 'NEW_FOLLOWERS'
  | 'POST_REACTION'
  | 'COMMENT_REACTION'
  | 'POST_COMMENT'
  | 'COMMENT_REPLY'
  | 'MENTION'
  | 'CONTENT_REMOVED'

export interface NotificationItem {
  id: number
  kind: NotificationKind
  createdAt: string
  read: boolean
  /** Tối đa 3 người gần nhất; tên trống khi máy chủ không lấy được. */
  people: {
    userId: string
    username: string | null
    displayName: string | null
    avatar: { url512: string | null; url128: string | null }
  }[]
  peopleCount: number
  /** Thứ tự trong chuông; dòng được gộp thêm thì tăng, còn `id` giữ nguyên. */
  position: number
  /** Trống với ba loại của bạn bè và với nội dung bị gỡ. */
  postId: string | null
  commentId: string | null
  /** Chỉ có ở CONTENT_REMOVED: loại nội dung bị gỡ và lúc nó được viết. */
  contentKind: 'POST' | 'COMMENT' | null
  contentAt: string | null
}

/** Tin máy chủ đẩy qua WebSocket. */
export type RealtimeEvent = { id: string } &
  /** `merged`: gộp vào một dòng đã có. */
  (
    | { type: 'notification.created'; data: NotificationItem & { merged: boolean } }
    | { type: 'notification.removed'; data: { id: number } }
    | { type: 'notification.unread'; data: { count: number } }
    | { type: 'presence.snapshot'; data: { known: boolean; online: string[] } }
    | { type: 'presence.changed'; data: { userId: string; online: boolean } }
    | { type: 'chat.message'; data: { conversationId: string; seq: number } }
    | { type: 'chat.changed'; data: { conversationId: string; seq: number } }
    | { type: 'chat.conversation'; data: { conversationId: string } }
    | { type: 'chat.receipts'; data: { conversationId: string; receipts: ChatReceipt[] } }
    /** File của bài hay bình luận của mình đã xong hoặc hỏng. */
    | { type: 'post.changed'; data: { postId: string; commentId: string | null } }
  )

export type PresenceEvent = Extract<RealtimeEvent, { type: `presence.${string}` }>
export type ChatEvent = Extract<RealtimeEvent, { type: `chat.${string}` }>

export interface NotificationPage {
  items: NotificationItem[]
  nextCursor: number | null
}

/** Người trong cuộc trò chuyện; tên trống khi tài khoản bị khoá hay không lấy được. */
export interface ChatPerson {
  userId: string
  username: string | null
  displayName: string | null
  avatar: Pick<Avatar, 'url512' | 'url128'>
}

export interface ChatMember extends ChatPerson {
  /** Nhóm có đúng một ADMIN (quản trị viên nhóm); cuộc riêng toàn MEMBER. */
  role: 'ADMIN' | 'MEMBER'
  deliveredSeq: number
  readSeq: number
}

export interface Conversation {
  id: string
  kind: 'DIRECT' | 'GROUP'
  name: string | null
  version: number
  lastSeq: number
  canSend: boolean
  blockedByMe: boolean
  /** Cài đặt của riêng người gọi. */
  muted: boolean
  members: ChatMember[]
}

export interface ConversationSummary {
  id: string
  kind: 'DIRECT' | 'GROUP'
  name: string | null
  /** Người kia của cuộc nhắn riêng; null với nhóm. */
  peer: ChatPerson | null
  /** Nhóm: hai thành viên đầu theo thứ tự vào, trừ mình; cuộc nhắn riêng: rỗng. */
  faces: string[]
  lastMessage: Omit<ChatMessage, 'clientMessageId' | 'replyTo' | 'attachments'> & {
    /** Loại của file đầu; null khi không có hay đã thu hồi. */
    attachment: AttachmentKind | 'POST' | null
    attachments: number
  }
  unread: boolean
  muted: boolean
}

export interface ConversationPage {
  items: ConversationSummary[]
  /** Của các nhóm: người trên ảnh, người gửi tin cuối và người dòng hệ thống nhắc tới. */
  people: ChatPerson[]
  nextCursor: string | null
}

/** Cuộc trò chuyện trong kết quả tìm; `faces` như ở danh sách. */
export interface SearchFound {
  id: string
  kind: 'DIRECT' | 'GROUP'
  name: string | null
  peer: ChatPerson | null
  faces: string[]
}

export interface SearchHit {
  conversation: SearchFound
  seq: number
  senderId: string
  sentAt: string
  snippet: string
}

export interface SearchPage {
  /** Chỉ có ở trang đầu khi tìm trong mọi cuộc. */
  conversations: SearchFound[]
  messages: SearchHit[]
  /** Người gửi các tin và các `faces`. */
  people: ChatPerson[]
  nextCursor: string | null
  /** Chưa tìm được trong tin nhắn: `messages` không nói được là có hay không. */
  messagesUnavailable: boolean
}

export interface ChatReceipt {
  userId: string
  deliveredSeq: number
  readSeq: number
}

/** Đọc từ tin gốc lúc máy chủ trả lời; chữ trống khi tin gốc đã thu hồi. */
export interface ChatQuote {
  seq: number
  senderId: string
  text: string
  recalled: boolean
  /** Loại của file đầu trong tin gốc. */
  attachment: AttachmentKind | 'POST' | null
}

export type AttachmentKind = 'IMAGE' | 'VIDEO'

export interface Attachment {
  id: string
  kind: AttachmentKind
  status: 'PROCESSING' | 'READY' | 'FAILED'
  width: number | null
  height: number | null
  durationMs: number | null
  error: 'INVALID_FILE' | 'TOO_MANY_PIXELS' | 'TOO_LONG' | 'PROCESSING_FAILED' | null
  /** Link ký sẵn tới CDN, sống 5 đến 10 phút; chỉ có khi READY. */
  small: string | null
  large: string | null
}

export interface UploadSlot {
  attachmentId: string
  uploadUrl: string
  expiresAt: string
}

/** Một file trong cột "Ảnh đã gửi". */
export interface SentAttachment {
  seq: number
  attachment: Attachment
}

export interface AttachmentPage {
  items: SentAttachment[]
  nextCursor: string | null
}

/** Dòng hệ thống của nhóm; người làm là `senderId`. Câu do trình duyệt viết. */
export interface SystemInfo {
  action: 'CREATED' | 'ADDED' | 'REMOVED' | 'LEFT' | 'RENAMED'
  /** Nhiều nhất 3 người đầu; `count` là có bao nhiêu. */
  userIds: string[]
  count: number
  /** Tên nhóm, với CREATED và RENAMED. */
  name: string | null
  /** Người lên thay, khi quản trị viên nhóm rời. */
  newAdminId: string | null
}

export interface ChatMessage {
  seq: number
  senderId: string
  kind: 'TEXT' | 'SYSTEM'
  text: string
  /** Null với tin chữ. */
  system: SystemInfo | null
  sentAt: string
  /** Chỉ có ở tin của chính mình. */
  clientMessageId?: string
  replyTo: ChatQuote | null
  /** Đã thu hồi: chữ trống, không còn trích dẫn. */
  recalled: boolean
  /** Đúng thứ tự người gửi chọn; trống với tin chữ và tin đã thu hồi. */
  attachments: Attachment[]
  /** Mã bài được chia sẻ vào chat; trống với tin thường và tin đã thu hồi. */
  sharedPostId?: string | null
}

export interface MessagePage {
  items: ChatMessage[]
  people: ChatPerson[]
  lastSeq: number
  unreadCount: number
}
