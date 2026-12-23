import { env } from '@/config/env'
import { http } from '@/services/http'
import { tokenStore } from '@/services/tokenStore'
import type { ApiError, RealtimeEvent } from '@/types/api'

export interface RealtimeHandlers {
  /** Mỗi lần nối được: lúc này có thể đã lỡ tin, nơi gọi tải lại. */
  onOpen: () => void
  onEvent: (event: RealtimeEvent) => void
  /** Mất kết nối ngoài ý muốn: điều chỉ biết qua tin đẩy không còn tin được. */
  onLost: () => void
}

const SESSION_REFUSED = 4401
const TOO_MANY = 4429
const FIRST_DELAY = 10_000
const MAX_DELAY = 30_000
/** Vẫn bị từ chối trong khoảng này sau khi đổi token thì coi như hết phiên. */
const REFRESH_AGAIN_AFTER = 60_000
const TYPES = [
  'notification.created',
  'notification.removed',
  'notification.unread',
  'presence.snapshot',
  'presence.changed',
]
const REMEMBERED = 200

function parse(text: string): RealtimeEvent | undefined {
  try {
    const message = JSON.parse(text)
    if (message?.v === 1 && TYPES.includes(message.type) && message.data) return message
  } catch {
    // Tin hỏng thì bỏ.
  }
}

export const realtimeService = {
  /** Giữ một kết nối, tự nối lại; trả về hàm dừng hẳn. */
  connect({ onOpen, onEvent, onLost }: RealtimeHandlers): () => void {
    let socket: WebSocket | undefined
    let timer: ReturnType<typeof setTimeout> | undefined
    /** Tăng mỗi khi bỏ kết nối, để việc đang chờ của kết nối cũ tự thôi. */
    let generation = 0
    let failures = 0
    let refreshedAt = -Infinity
    let offline = false
    const seen = new Set<string>()

    const drop = () => {
      generation++
      clearTimeout(timer)
      if (!socket) return
      socket.onopen = socket.onmessage = socket.onclose = null
      socket.close()
      socket = undefined
    }

    // Lần đầu chờ ngẫu nhiên để mọi người không cùng nối lại một lúc.
    const retry = (delay?: number) => {
      const wait =
        delay ??
        (failures === 0
          ? Math.random() * FIRST_DELAY
          : Math.min(MAX_DELAY, FIRST_DELAY * 2 ** (failures - 1)))
      failures++
      clearTimeout(timer)
      timer = setTimeout(() => void open(), wait)
    }

    const renew = async () => {
      const mine = generation
      const again = Date.now() - refreshedAt < REFRESH_AGAIN_AFTER
      refreshedAt = Date.now()
      const renewed = !again && (await tokenStore.refresh())
      if (mine !== generation) return
      if (renewed) void open()
      else void tokenStore.expire()
    }

    const receive = (text: string) => {
      const event = parse(text)
      if (!event || seen.has(event.id)) return
      seen.add(event.id)
      if (seen.size > REMEMBERED) seen.delete(seen.values().next().value!)
      onEvent(event)
    }

    const open = async () => {
      const mine = ++generation
      try {
        const { data } = await http.post<{ ticket: string }>('/notifications/ws-tickets')
        if (mine !== generation) return
        // Không ghi địa chỉ này ra log: nó chứa vé.
        socket = new WebSocket(`${env.wsUrl}?ticket=${encodeURIComponent(data.ticket)}`)
      } catch (error) {
        // 401 thì http đã bỏ phiên, không còn gì để thử.
        if (mine === generation && (error as ApiError).status !== 401) retry()
        return
      }
      socket.onopen = () => {
        failures = 0
        onOpen()
      }
      socket.onmessage = ({ data }) => receive(data as string)
      socket.onclose = ({ code }) => {
        socket = undefined
        onLost()
        if (code === SESSION_REFUSED) void renew()
        else retry(code === TOO_MANY ? MAX_DELAY : undefined)
      }
    }

    const goOffline = () => {
      offline = true
      const connected = !!socket
      drop()
      if (connected) onLost()
    }
    const goOnline = () => {
      if (!offline) return
      offline = false
      failures = 0
      retry()
    }
    window.addEventListener('offline', goOffline)
    window.addEventListener('online', goOnline)
    void open()

    return () => {
      window.removeEventListener('offline', goOffline)
      window.removeEventListener('online', goOnline)
      drop()
    }
  },
}
