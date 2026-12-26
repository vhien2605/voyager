import { useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { ChatContext } from '@/contexts/chatContext'
import { NotificationsContext, type NotificationsState } from '@/contexts/notificationsContext'
import { postSignals } from '@/contexts/postSignals'
import { PresenceFeedContext } from '@/contexts/presenceContext'
import { useAuth } from '@/hooks/useAuth'
import { notificationService } from '@/services/notificationService'
import { realtimeService } from '@/services/realtimeService'
import { socialService } from '@/services/socialService'
import { isKnownKind } from '@/utils/notificationTarget'

/** Giữ các con số trên thanh đầu trang; lỗi thì giữ số cũ, không làm hỏng trang. */
export function NotificationsProvider({ children }: { children: ReactNode }) {
  const myId = useAuth().user?.profile.sub
  const [counts, setCounts] = useState<{ of?: string; unread: number; invitations: number }>({
    unread: 0,
    invitations: 0,
  })
  // revision: phải hỏi lại máy chủ; pushed: máy chủ vừa đẩy số mới, không cần hỏi số chưa đọc.
  const [revision, setRevision] = useState(0)
  const [pushed, setPushed] = useState(0)
  const [opened, setOpened] = useState(0)
  const markOpened = useCallback(() => setOpened((it) => it + 1), [])
  const [notice, setNotice] = useState<NotificationsState['notice'] & { of: string }>()
  const refresh = useCallback(() => setRevision((it) => it + 1), [])
  const dismissNotice = useCallback(() => setNotice(undefined), [])
  /** Id các dòng đang hiện, mỗi danh sách đang mở một tập. */
  const lists = useRef(new Set<Set<number>>())
  const showing = useCallback((ids: number[]) => {
    const list = new Set(ids)
    lists.current.add(list)
    return () => void lists.current.delete(list)
  }, [])
  /** Đếm số lần được đẩy, để câu trả lời REST chậm hơn không đè số mới. */
  const pushes = useRef(0)
  const presence = useContext(PresenceFeedContext)
  const chat = useContext(ChatContext).feed

  const keep = useCallback(
    (of: string, part: { unread?: number; invitations?: number }) =>
      setCounts((shown) => ({
        ...(shown.of === of ? shown : { unread: 0, invitations: 0 }),
        ...part,
        of,
      })),
    [],
  )

  useEffect(() => {
    if (!myId) return
    let active = true
    const before = pushes.current
    notificationService.getUnreadCount().then(
      (unread) => active && before === pushes.current && keep(myId, { unread }),
      () => {},
    )
    return () => {
      active = false
    }
  }, [myId, revision, keep])

  useEffect(() => {
    if (!myId) return
    let active = true
    socialService.getRequests('INCOMING', 0, 1).then(
      ({ total }) => active && keep(myId, { invitations: total }),
      () => {},
    )
    return () => {
      active = false
    }
  }, [myId, revision, pushed, keep])

  useEffect(() => {
    if (!myId) return
    const stop = realtimeService.connect({
      onOpen: () => {
        refresh()
        chat()
      },
      onLost: () => presence(myId),
      onEvent: (event) => {
        if (event.type === 'presence.snapshot' || event.type === 'presence.changed') {
          presence(myId, event)
        } else if (event.type === 'notification.unread') {
          pushes.current++
          keep(myId, { unread: event.data.count })
          setPushed((it) => it + 1)
        } else if (event.type === 'notification.created') {
          const { data } = event
          if (!isKnownKind(data)) return
          // Dòng gộp hay dòng đang hiện: không báo lần nữa; danh sách tải lại theo số được đẩy.
          const known = data.merged || [...lists.current].some((list) => list.has(data.id))
          setNotice((shown) => {
            if (shown?.item.id === data.id) return { ...shown, item: data }
            return known ? shown : { key: event.id, item: data, of: myId }
          })
        } else if (event.type === 'notification.removed') {
          setNotice((shown) => (shown?.item.id === event.data.id ? undefined : shown))
        } else if (event.type === 'post.changed') {
          postSignals.tell(event.data)
        } else {
          chat(event)
        }
      },
    })
    // Đăng xuất hay đổi người thì không giữ lại trạng thái.
    return () => {
      stop()
      presence(myId)
    }
  }, [myId, refresh, keep, presence, chat])

  // Quay lại tab thì lấy số mới.
  useEffect(() => {
    window.addEventListener('focus', refresh)
    return () => window.removeEventListener('focus', refresh)
  }, [refresh])

  const mine = counts.of === myId
  const unread = mine ? counts.unread : 0
  const invitations = mine ? counts.invitations : 0
  const shownNotice = notice?.of === myId ? notice : undefined
  const value = useMemo(
    () => ({
      unread,
      invitations,
      revision: revision + pushed,
      refresh,
      opened,
      markOpened,
      showing,
      notice: shownNotice,
      dismissNotice,
    }),
    [
      unread,
      invitations,
      revision,
      pushed,
      refresh,
      opened,
      markOpened,
      showing,
      shownNotice,
      dismissNotice,
    ],
  )
  return <NotificationsContext value={value}>{children}</NotificationsContext>
}
