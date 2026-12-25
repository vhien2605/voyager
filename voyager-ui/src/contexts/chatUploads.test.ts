import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { forgetUploads, uploadFiles, type UploadFile } from '@/contexts/chatUploads'

const file = (name: string, size = 100) => {
  const made = new File(['x'], name, { type: 'image/png' })
  Object.defineProperty(made, 'size', { value: size })
  return made
}
const files = (count: number): UploadFile[] =>
  Array.from({ length: count }, (_, i) => ({ file: file(`${i + 1}`) }))

let asked: number
const request = vi.fn(async (wanted: unknown[]) =>
  wanted.map(() => ({
    attachmentId: `id-${++asked}`,
    uploadUrl: `u-${asked}`,
    expiresAt: '',
  })),
)
const put = vi.fn(async (_url: string, _file: File, _loaded: (bytes: number) => void) => {})
const progress = vi.fn()
const run = (list: UploadFile[], signal = new AbortController().signal) =>
  uploadFiles(list, { request, put, signal, progress })

beforeEach(() => {
  vi.useFakeTimers()
  asked = 0
  request.mockClear()
  put.mockReset()
  put.mockImplementation(async () => {})
  progress.mockReset()
})
afterEach(() => vi.useRealTimers())

describe('tải file lên', () => {
  it('asks with kind, type and size, puts each file to its link, ids in the order chosen', async () => {
    const release: (() => void)[] = []
    put.mockImplementation(() => new Promise<void>((done) => release.push(done)))
    const list = files(3)
    const done = run(list)
    await vi.advanceTimersByTimeAsync(0)
    // Xong theo thứ tự ngược lại.
    release.toReversed().forEach((it) => it())

    expect(await done).toEqual(['id-1', 'id-2', 'id-3'])
    expect(request.mock.calls[0][0][0]).toEqual({
      kind: 'IMAGE',
      contentType: 'image/png',
      size: 100,
    })
    expect(put.mock.calls.map(([url, it]) => [url, it.name])).toEqual([
      ['u-1', '1'],
      ['u-2', '2'],
      ['u-3', '3'],
    ])
  })

  it('uploads at most 3 files at once', async () => {
    let running = 0
    let most = 0
    put.mockImplementation(async () => {
      most = Math.max(most, ++running)
      await new Promise((done) => setTimeout(done, 10))
      running--
    })
    const done = run(files(10))
    await vi.advanceTimersByTimeAsync(100)
    await done

    expect(most).toBe(3)
    expect(put).toHaveBeenCalledTimes(10)
  })

  it('reports one progress of all the bytes', async () => {
    put.mockImplementation(async (_, it, loaded) => loaded(it.size / 2))
    await run([{ file: file('a', 100) }, { file: file('b', 300) }])

    const seen = progress.mock.calls.map(([percent]) => percent)
    expect(seen).toContain(12)
    expect(seen.at(-1)).toBe(100)
  })

  it('does not upload again what was completely uploaded, the cut one starts over', async () => {
    put.mockImplementation(async (url) => {
      if (url === 'u-2') throw { status: 0 }
    })
    const list = files(3)
    await expect(run(list)).rejects.toEqual({ status: 0 })
    put.mockReset()
    vi.advanceTimersByTime(49 * 60_000)

    expect(await run(list)).toEqual(['id-1', 'id-4', 'id-3'])
    expect(request.mock.calls[1][0]).toHaveLength(1)
    expect(put.mock.calls.map(([, it]) => it.name)).toEqual(['2'])
  })

  it('uploads again after 50 minutes: the server takes a file for one hour only', async () => {
    const list = files(2)
    await run(list)
    vi.advanceTimersByTime(50 * 60_000)

    expect(await run(list)).toEqual(['id-3', 'id-4'])
    expect(put).toHaveBeenCalledTimes(4)
  })

  it('forgets the named files, or all of them', async () => {
    const list = files(3)
    await run(list)
    forgetUploads(list, ['id-2'])
    expect(await run(list)).toEqual(['id-1', 'id-4', 'id-3'])
    forgetUploads(list)
    expect(await run(list)).toEqual(['id-5', 'id-6', 'id-7'])
  })

  it('starts nothing more once it is cancelled', async () => {
    const cancel = new AbortController()
    put.mockImplementation(async () => {
      cancel.abort()
      throw { status: 0 }
    })
    await expect(run(files(10), cancel.signal)).rejects.toBeDefined()

    expect(put.mock.calls.length).toBeLessThanOrEqual(3)
  })

  it('does not put anything when cancelled while the links are asked for', async () => {
    const cancel = new AbortController()
    const done = run(files(2), cancel.signal)
    cancel.abort()

    await expect(done).rejects.toBeDefined()
    expect(put).not.toHaveBeenCalled()
  })
})
