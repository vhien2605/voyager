import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ReactionButton } from '@/components/post/ReactionButton'
import { REACTIONS } from '@/constants/reactions'
import type { ReactionTarget } from '@/hooks/useReaction'
import { reactionService } from '@/services/reactionService'
import type { ReactionKind, Reactions } from '@/types/post'

vi.mock('@/services/reactionService', () => ({
  reactionService: { put: vi.fn(), remove: vi.fn(), people: vi.fn() },
}))
const service = vi.mocked(reactionService)

/** Số của máy chủ: `others` người khác đã Thích, cộng cảm xúc của mình. */
function state(mine: ReactionKind | null, others = 0): Reactions {
  const counts = { LIKE: others, LOVE: 0, HAHA: 0, WOW: 0, SAD: 0, ANGRY: 0 }
  if (mine) counts[mine] += 1
  return { total: others + (mine ? 1 : 0), counts, mine }
}

let shown: Reactions
const gone = vi.fn()
let made = 0

function Harness({ target, initial }: { target: ReactionTarget; initial: Reactions }) {
  const [reactions, setReactions] = useState(initial)
  shown = reactions
  return (
    <ReactionButton target={target} reactions={reactions} onChange={setReactions} onGone={gone} />
  )
}
const open = (initial = state(null, 2), type: ReactionTarget['type'] = 'post') => {
  const target = { type, id: `${type}-${++made}` }
  render(<Harness target={target} initial={initial} />)
  return target
}

const main = () => document.querySelector<HTMLButtonElement>('[aria-keyshortcuts]')!
const row = () => screen.queryByRole('group', { name: 'Chọn cảm xúc' })
const choice = (name: string) =>
  [...row()!.querySelectorAll('button')].find((it) => it.getAttribute('aria-label') === name)!
const wait = (ms = 1000) => act(() => vi.advanceTimersByTimeAsync(ms))

describe('ReactionButton', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.useFakeTimers()
    service.put.mockImplementation(async (_, kind) => state(kind, 2))
    service.remove.mockImplementation(async () => state(null, 2))
  })
  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('a click likes at once, another takes the present reaction away', async () => {
    const target = open()

    fireEvent.click(screen.getByRole('button', { name: 'Thích', pressed: false }))
    expect(shown).toEqual(state('LIKE', 2))
    expect(main().getAttribute('aria-pressed')).toBe('true')
    await wait()
    expect(service.put.mock.calls).toEqual([[target, 'LIKE']])

    fireEvent.click(main())
    expect(shown).toEqual(state(null, 2))
    await wait()
    expect(service.remove.mock.calls).toEqual([[target]])
  })

  it('shows the name and colour of the chosen one', () => {
    open(state('LOVE'))

    expect(main().textContent).toContain('Yêu thích')
    expect(main().textContent).toContain('❤️')
    expect(main().className).toContain('text-danger')
  })

  it('a comment has text only', () => {
    open(state('LOVE'), 'comment')

    expect(main().textContent).toBe('Yêu thích')
  })

  it('sends only the last state of 5 fast clicks', async () => {
    const target = open()

    for (let i = 0; i < 5; i++) {
      fireEvent.click(main())
      await wait(50)
    }
    await wait()

    expect(service.put.mock.calls).toEqual([[target, 'LIKE']])
    expect(service.remove).not.toHaveBeenCalled()
    expect(shown).toEqual(state('LIKE', 2))
  })

  it('sends nothing when fast clicks end where they started', async () => {
    open()

    fireEvent.click(main())
    fireEvent.click(main())
    await wait()

    expect(service.put).not.toHaveBeenCalled()
    expect(service.remove).not.toHaveBeenCalled()
    expect(shown).toEqual(state(null, 2))
  })

  it('never has two requests under way; the last state follows the answer', async () => {
    let answer!: (value: Reactions) => void
    service.put.mockImplementationOnce(() => new Promise((resolve) => (answer = resolve)))
    open()
    fireEvent.click(main())
    await wait()

    fireEvent.keyDown(main(), { key: 'ArrowUp' })
    fireEvent.click(choice('Yêu thích'))
    await wait()
    expect(service.put).toHaveBeenCalledTimes(1)

    fireEvent.click(main())
    await wait()

    expect(service.put).toHaveBeenCalledTimes(1)
    expect(service.remove).not.toHaveBeenCalled()
    // Người khác vừa bày tỏ thêm: số theo máy chủ, cảm xúc theo lần bấm cuối.
    await act(async () => answer(state('LIKE', 9)))
    expect(shown).toEqual(state(null, 9))
    await wait()
    expect(service.remove).toHaveBeenCalledTimes(1)
  })

  it('takes the numbers of the server', async () => {
    service.put.mockResolvedValue(state('LIKE', 41))
    open()

    fireEvent.click(main())
    await wait()

    expect(shown).toEqual(state('LIKE', 41))
  })

  const retryAt = '2026-12-25T10:20:30'
  it.each([
    [0, 'Không có kết nối. Chưa lưu được cảm xúc.'],
    [409, 'Chưa lưu được cảm xúc. Vui lòng thử lại.'],
    [429, 'Bạn bày tỏ quá nhanh. Làm tiếp được từ 10:20:30.'],
    [503, 'Máy chủ đang bận. Chưa lưu được cảm xúc, vui lòng thử lại sau.'],
  ])('on status %i puts the state before back and says why', async (status, text) => {
    service.put.mockRejectedValue({ status, retryAt: status === 429 ? retryAt : undefined })
    open(state(null, 2))

    fireEvent.click(main())
    await wait()

    expect(shown).toEqual(state(null, 2))
    expect(screen.getByRole('status').textContent).toContain(text)
    expect(gone).not.toHaveBeenCalled()
    await wait(6000)
    expect(screen.queryByRole('status')).toBeNull()
  })

  it('goes back to what the server confirmed last', async () => {
    open()
    fireEvent.click(main())
    await wait()
    service.remove.mockRejectedValue({ status: 503 })

    fireEvent.click(main())
    await wait()

    expect(shown).toEqual(state('LIKE', 2))
  })

  it('calls onGone on 404', async () => {
    service.put.mockRejectedValue({ status: 404 })
    open()

    fireEvent.click(main())
    await wait()

    expect(gone).toHaveBeenCalledTimes(1)
    expect(screen.queryByRole('status')).toBeNull()
  })

  it('opens the row after resting the mouse, not on passing, and closes after leaving', async () => {
    open()

    fireEvent.pointerEnter(main(), { pointerType: 'mouse' })
    await wait(100)
    fireEvent.pointerLeave(main().parentElement!, { pointerType: 'mouse' })
    await wait()
    expect(row()).toBeNull()

    fireEvent.pointerEnter(main().parentElement!, { pointerType: 'mouse' })
    await wait(600)
    expect(row()).not.toBeNull()
    fireEvent.pointerLeave(main().parentElement!, { pointerType: 'mouse' })
    await wait()
    expect(row()).toBeNull()
  })

  it('opens on a long press by touch, and the release does not like', async () => {
    open()

    fireEvent.pointerDown(main(), { pointerType: 'touch', clientX: 10, clientY: 10 })
    await wait(600)
    fireEvent.pointerUp(main(), { pointerType: 'touch' })
    fireEvent.pointerLeave(main().parentElement!, { pointerType: 'touch' })
    fireEvent.click(main())
    await wait()

    expect(row()).not.toBeNull()
    expect(service.put).not.toHaveBeenCalled()
    expect(shown.mine).toBeNull()
    // Không mở bảng của hệ thống và không bôi chọn chữ.
    expect(fireEvent.contextMenu(main())).toBe(false)
    expect(main().className).toContain('select-none')
    expect(main().className).toContain('[-webkit-touch-callout:none]')

    fireEvent.click(choice('Wow'))
    expect(shown.mine).toBe('WOW')
    expect(row()).toBeNull()
  })

  it('a short tap likes; a finger that moves (scrolling) does not open the row', async () => {
    open()

    fireEvent.pointerDown(main(), { pointerType: 'touch', clientX: 10, clientY: 10 })
    fireEvent.pointerUp(main(), { pointerType: 'touch' })
    fireEvent.click(main())
    expect(shown.mine).toBe('LIKE')

    fireEvent.pointerDown(main(), { pointerType: 'touch', clientX: 10, clientY: 10 })
    fireEvent.pointerMove(main(), { pointerType: 'touch', clientX: 10, clientY: 60 })
    await wait()
    expect(row()).toBeNull()
  })

  it('a touch outside closes the row', async () => {
    open()
    fireEvent.pointerDown(main(), { pointerType: 'touch' })
    await wait(600)

    fireEvent.pointerDown(document.body)

    expect(row()).toBeNull()
  })

  it.each(REACTIONS)('chooses $name by keyboard alone', async ({ kind, name }) => {
    const target = open()
    main().focus()

    fireEvent.keyDown(main(), { key: 'ArrowUp' })
    expect(document.activeElement).toBe(choice('Thích'))
    const steps = REACTIONS.findIndex((it) => it.kind === kind)
    for (let i = 0; i < steps; i++) {
      fireEvent.keyDown(document.activeElement!, { key: 'ArrowRight' })
    }
    expect(document.activeElement).toBe(choice(name))
    // Enter trên nút là một lần bấm.
    fireEvent.click(document.activeElement!)

    expect(row()).toBeNull()
    expect(document.activeElement).toBe(main())
    expect(main().textContent).toContain(name)
    await wait()
    expect(service.put.mock.calls).toEqual([[target, kind]])
  })

  it('Escape closes and returns to the button; the arrows go round', () => {
    open(state('HAHA'))

    fireEvent.keyDown(main(), { key: 'ArrowUp' })
    expect(document.activeElement).toBe(choice('Haha'))
    expect(choice('Haha').getAttribute('aria-pressed')).toBe('true')
    expect(choice('Wow').getAttribute('aria-pressed')).toBe('false')
    fireEvent.keyDown(document.activeElement!, { key: 'ArrowLeft' })
    fireEvent.keyDown(document.activeElement!, { key: 'ArrowLeft' })
    fireEvent.keyDown(document.activeElement!, { key: 'ArrowLeft' })
    expect(document.activeElement).toBe(choice('Phẫn nộ'))

    fireEvent.keyDown(document.activeElement!, { key: 'Escape' })

    expect(row()).toBeNull()
    expect(document.activeElement).toBe(main())
  })

  it('has its own button for screen readers, and pressing the chosen one takes it away', () => {
    open(state('SAD'))

    fireEvent.click(screen.getByRole('button', { name: 'Chọn cảm xúc khác' }))
    fireEvent.click(choice('Buồn'))

    expect(shown.mine).toBeNull()
  })

  it('closes when Tab leaves', () => {
    open()
    fireEvent.keyDown(main(), { key: 'ArrowUp' })

    fireEvent.blur(document.activeElement!, { relatedTarget: document.body })

    expect(row()).toBeNull()
  })
})
