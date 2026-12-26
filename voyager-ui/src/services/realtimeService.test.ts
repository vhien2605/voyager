import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { realtimeService } from '@/services/realtimeService'
import { tokenStore } from '@/services/tokenStore'

const post = vi.hoisted(() => vi.fn())
vi.mock('@/services/http', () => ({ http: { post } }))

class FakeSocket {
  static all: FakeSocket[] = []
  onopen: (() => void) | null = null
  onmessage: ((event: { data: string }) => void) | null = null
  onclose: ((event: { code: number }) => void) | null = null
  closed = false
  url: string
  constructor(url: string) {
    this.url = url
    FakeSocket.all.push(this)
  }
  close() {
    this.closed = true
  }
  open() {
    this.onopen?.()
  }
  drop(code = 1006) {
    this.onclose?.({ code })
  }
  send(message: unknown) {
    this.onmessage?.({ data: typeof message === 'string' ? message : JSON.stringify(message) })
  }
}

const sockets = () => FakeSocket.all
const last = () => FakeSocket.all[FakeSocket.all.length - 1]
const wait = (ms: number) => vi.advanceTimersByTimeAsync(ms)
const unread = (id: string, count = 1) => ({
  v: 1,
  type: 'notification.unread',
  id,
  at: 'x',
  data: { count },
})

describe('realtimeService', () => {
  const onOpen = vi.fn()
  const onEvent = vi.fn()
  const onLost = vi.fn()
  const refresh = vi.fn()
  const expire = vi.fn()
  let stop = () => {}
  const start = async () => {
    stop = realtimeService.connect({ onOpen, onEvent, onLost })
    await wait(0)
  }

  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    FakeSocket.all = []
    vi.stubGlobal('WebSocket', FakeSocket)
    vi.spyOn(Math, 'random').mockReturnValue(0.5)
    let ticket = 0
    post.mockImplementation(async () => ({ data: { ticket: `t${++ticket}` } }))
    refresh.mockResolvedValue(true)
    tokenStore.refresh = refresh
    tokenStore.expire = expire
  })
  afterEach(() => {
    stop()
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('asks for a ticket and opens one socket on the same host at once', async () => {
    await start()

    expect(post).toHaveBeenCalledWith('/notifications/ws-tickets')
    expect(sockets().map((it) => it.url)).toEqual([`ws://${location.host}/ws?ticket=t1`])
    last().open()
    expect(onOpen).toHaveBeenCalledTimes(1)
  })

  it('waits a random delay first, then 10 seconds every time', async () => {
    await start()
    last().open()

    let count = 1
    for (const delay of [5_000, 10_000, 10_000, 10_000, 10_000]) {
      last().drop()
      await wait(delay - 1)
      expect(sockets()).toHaveLength(count)
      await wait(1)
      expect(sockets()).toHaveLength(++count)
    }
    last().open()
    last().drop()
    await wait(5_000)
    expect(sockets()).toHaveLength(count + 1)
  })

  it('keeps trying when the ticket cannot be had', async () => {
    post.mockRejectedValueOnce({ status: 503 })
    await start()
    expect(sockets()).toHaveLength(0)

    await wait(5_000)

    expect(sockets()).toHaveLength(1)
  })

  it('gives up when the API no longer accepts the token', async () => {
    post.mockRejectedValue({ status: 401 })
    await start()

    await wait(120_000)

    expect(post).toHaveBeenCalledTimes(1)
  })

  it('waits 30 seconds when there are too many connections', async () => {
    await start()
    last().open()

    last().drop(4429)
    await wait(29_999)
    expect(sockets()).toHaveLength(1)
    await wait(1)

    expect(sockets()).toHaveLength(2)
  })

  it('renews the token once when the session is refused, then asks for a new ticket', async () => {
    await start()
    last().open()

    last().drop(4401)
    await wait(0)

    expect(refresh).toHaveBeenCalledTimes(1)
    expect(sockets()).toHaveLength(2)
    expect(expire).not.toHaveBeenCalled()

    last().open()
    last().drop(4401)
    await wait(120_000)

    expect(refresh).toHaveBeenCalledTimes(1)
    expect(expire).toHaveBeenCalledTimes(1)
    expect(sockets()).toHaveLength(2)
  })

  it('expires the login when the token cannot be renewed', async () => {
    refresh.mockResolvedValue(false)
    await start()
    last().open()

    last().drop(4401)
    await wait(120_000)

    expect(expire).toHaveBeenCalledTimes(1)
    expect(sockets()).toHaveLength(1)
  })

  it('passes each message on once and ignores what it does not know', async () => {
    await start()
    last().open()

    last().send(unread('a'))
    last().send(unread('a'))
    last().send({ v: 1, type: 'chat.typing', id: 'b', data: {} })
    last().send({ v: 2, type: 'notification.unread', id: 'c', data: { count: 9 } })
    last().send('not json')
    last().send('null')
    last().drop()
    await wait(5_000)
    last().send(unread('a'))
    last().send(unread('d', 2))

    expect(onEvent.mock.calls.map(([event]) => event.id)).toEqual(['a', 'd'])
  })

  it('passes on the presence messages', async () => {
    await start()
    last().open()

    last().send({ v: 1, type: 'presence.snapshot', id: 'p1', data: { known: true, online: ['2'] } })
    last().send({ v: 1, type: 'presence.changed', id: 'p2', data: { userId: '2', online: false } })

    expect(onEvent.mock.calls.map(([event]) => event.type)).toEqual([
      'presence.snapshot',
      'presence.changed',
    ])
  })

  it('says when the connection is lost, but not when stopped', async () => {
    await start()
    last().open()

    last().drop()
    expect(onLost).toHaveBeenCalledTimes(1)
    await wait(5_000)
    last().open()
    window.dispatchEvent(new Event('offline'))
    expect(onLost).toHaveBeenCalledTimes(2)
    window.dispatchEvent(new Event('online'))
    await wait(5_000)
    stop()

    expect(onLost).toHaveBeenCalledTimes(2)
  })

  it('never reconnects once stopped', async () => {
    await start()
    last().open()
    last().drop()

    stop()
    window.dispatchEvent(new Event('online'))
    await wait(120_000)

    expect(sockets()).toHaveLength(1)
  })

  it('opens nothing when stopped while the ticket is on its way', async () => {
    stop = realtimeService.connect({ onOpen, onEvent, onLost })
    stop()
    await wait(0)

    expect(sockets()).toHaveLength(0)
  })

  it('closes itself when offline and comes back after a random delay', async () => {
    await start()
    last().open()

    window.dispatchEvent(new Event('offline'))
    expect(last().closed).toBe(true)
    await wait(120_000)
    expect(sockets()).toHaveLength(1)

    window.dispatchEvent(new Event('online'))
    await wait(4_999)
    expect(sockets()).toHaveLength(1)
    await wait(1)
    expect(sockets()).toHaveLength(2)

    window.dispatchEvent(new Event('online'))
    await wait(120_000)
    expect(sockets()).toHaveLength(2)
  })

  it('passes the four chat signals on', async () => {
    await start()
    last().open()

    const types = ['chat.message', 'chat.changed', 'chat.conversation', 'chat.receipts']
    types.forEach((type, i) => last().send({ v: 1, type, id: `c${i}`, at: 'x', data: {} }))

    expect(onEvent.mock.calls.map(([event]) => event.type)).toEqual(types)
  })

  it('passes on the signal that the files of a post changed', async () => {
    await start()
    last().open()

    const data = { postId: 'p1', commentId: null }
    last().send({ v: 1, type: 'post.changed', id: 'f1', at: 'x', data })

    expect(onEvent.mock.calls.map(([event]) => event.type)).toEqual(['post.changed'])
  })
})
