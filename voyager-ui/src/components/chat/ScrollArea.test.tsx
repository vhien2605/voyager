import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ScrollArea } from '@/components/chat/ScrollArea'

/** jsdom không dàn trang: mỗi dòng cao 100, khung cao 300. */
function layout() {
  const box = screen.getByTestId('scroll')
  let top = 0
  const height = () => box.querySelectorAll('[data-anchor]').length * 100
  Object.defineProperties(box, {
    scrollTop: {
      get: () => top,
      set: (value: number) => {
        top = value
      },
      configurable: true,
    },
    scrollHeight: { get: height, configurable: true },
    clientHeight: { get: () => 300, configurable: true },
  })
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (
    this: HTMLElement,
  ) {
    const index = [...box.querySelectorAll('[data-anchor]')].indexOf(this)
    const y = index < 0 ? 0 : index * 100 - top
    return { top: y, bottom: y + (index < 0 ? 300 : 100) } as DOMRect
  })
  return box
}

const rows = (from: number, to: number) =>
  Array.from({ length: to - from + 1 }, (_, i) => (
    <p key={from + i} data-anchor>
      {from + i}
    </p>
  ))

describe('ScrollArea', () => {
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })
  const onNearTop = vi.fn()
  const area = (from: number, to: number, sent = 0) => (
    <ScrollArea sent={sent} onNearTop={onNearTop}>
      {rows(from, to)}
    </ScrollArea>
  )

  it('keeps what is being read in place when older rows come', () => {
    const view = render(area(11, 20))
    const box = layout()
    box.scrollTop = 40

    view.rerender(area(1, 20))

    expect(box.scrollTop).toBe(1040)
  })

  it('stays at the bottom, and goes there after sending', () => {
    const view = render(area(1, 10))
    const box = layout()
    box.scrollTop = 700

    view.rerender(area(1, 11))
    expect(box.scrollTop).toBe(1100)

    box.scrollTop = 200
    view.rerender(area(1, 12))
    expect(box.scrollTop).toBe(200)
    view.rerender(area(1, 13, 1))
    expect(box.scrollTop).toBe(1300)
  })

  it('asks for older rows near the top only', () => {
    render(area(1, 10))
    const box = layout()
    box.scrollTop = 500
    fireEvent.scroll(box)
    expect(onNearTop).not.toHaveBeenCalled()

    box.scrollTop = 20
    fireEvent.scroll(box)
    expect(onNearTop).toHaveBeenCalledTimes(1)
  })
})
