import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { PostMedia } from '@/components/post/PostMedia'
import { testFile, testVideo } from '@/components/post/testFiles'
import type { PostFile } from '@/types/post'

const renew = vi.fn(async () => undefined as { attachments: PostFile[] } | undefined)
const many = (n: number) => Array.from({ length: n }, (_, i) => testFile(`f${i + 1}`))
const show = (items: PostFile[], more: Partial<Parameters<typeof PostMedia>[0]> = {}) =>
  render(<PostMedia items={items} renew={renew} {...more} />)
const pictures = (root: HTMLElement) =>
  [...root.querySelectorAll('img')].map((it) => it.getAttribute('src')!)
const sizes = (root: HTMLElement) => pictures(root).map((it) => it.split('/').pop()!.split('.')[0])
const viewer = () => screen.getByRole('dialog')
const shownInViewer = () => viewer().querySelector('img')!.getAttribute('src')

describe('PostMedia', () => {
  beforeAll(() => {
    HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
      this.open = true
    }
    HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
      this.open = false
    }
    HTMLMediaElement.prototype.play = async () => {}
  })
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it.each([
    [1, ['1080']],
    [2, ['1080', '1080']],
    [3, ['1080', '1080', '1080']],
    [4, ['1080', '480', '480', '480']],
    [5, ['1080', '1080', '480', '480', '480']],
    [10, ['1080', '1080', '480', '480', '480']],
  ])('lays out %i pictures in the order chosen', (n, wanted) => {
    const { container } = show(many(n))

    expect(sizes(container)).toEqual(wanted)
    expect(pictures(container).map((it) => it.split('/')[3])).toEqual(
      wanted.map((_, i) => `f${i + 1}`),
    )
    expect(screen.queryByText(/^\+/)?.textContent).toBe(n > 5 ? `+${n - 5}` : undefined)
  })

  it('keeps one picture in its own shape within limits, sized before it loads', () => {
    const shape = (width: number, height: number) => {
      const { container } = show([testFile('a', { width, height })])
      const ratio = container.querySelector<HTMLElement>('[data-cell]')!.style.aspectRatio
      cleanup()
      return Number(ratio.split('/')[0])
    }
    expect(shape(1200, 800)).toBeCloseTo(1.5)
    expect(shape(800, 1000)).toBeCloseTo(0.8)
    expect(shape(500, 3000)).toBeCloseTo(0.8)
    expect(shape(4000, 500)).toBeCloseTo(1.91)
  })

  it('uses the small picture for a comment', () => {
    const { container } = show([testFile('a')], { size: 'comment' })
    expect(sizes(container)).toEqual(['480'])
  })

  it('holds a calm box for what is still being processed', () => {
    const waiting = { status: 'PROCESSING' as const, small: null, medium: null, large: null }
    const { container } = show([testFile('a', waiting), testVideo('v', waiting)])

    expect(screen.getByText('Đang xử lý ảnh')).toBeTruthy()
    expect(screen.getByText('Đang xử lý video')).toBeTruthy()
    expect(container.querySelector('img, video, button')).toBeNull()
  })

  it('tells why an item failed, outside the grid, and drops it', async () => {
    const onDrop = vi.fn(async () => {})
    const failed = { status: 'FAILED' as const, small: null, medium: null, large: null }
    const { container } = show(
      [...many(6), testFile('x', { ...failed, error: 'TOO_MANY_PIXELS' })],
      { onDrop },
    )

    expect(sizes(container)).toHaveLength(5)
    expect(screen.getByText('+1')).toBeTruthy()
    expect(screen.getByText(/Quá 52 triệu điểm ảnh/)).toBeTruthy()
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Bỏ mục này' })))
    expect(onDrop).toHaveBeenCalledWith('x')
  })

  it('says when dropping did not work', async () => {
    const onDrop = vi.fn(async () => Promise.reject({ status: 400 }))
    show([testFile('x', { status: 'FAILED', error: 'INVALID_FILE' })], { onDrop })

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Bỏ mục này' })))

    expect(screen.getByRole('alert').textContent).toContain('xoá bài')
  })

  it('opens the large picture and moves with arrow keys and by swiping', () => {
    show(many(7))
    fireEvent.click(screen.getByRole('button', { name: 'Xem ảnh 5 trên 7, còn 2 mục nữa' }))

    expect(shownInViewer()).toContain('/f5/2048')
    fireEvent.keyDown(viewer(), { key: 'ArrowRight' })
    expect(shownInViewer()).toContain('/f6/2048')
    fireEvent.keyDown(viewer(), { key: 'ArrowLeft' })
    expect(shownInViewer()).toContain('/f5/2048')

    const swipe = (from: number, to: number) => {
      fireEvent.touchStart(viewer(), { touches: [{ clientX: from, clientY: 100 }] })
      fireEvent.touchEnd(viewer(), { changedTouches: [{ clientX: to, clientY: 110 }] })
    }
    swipe(300, 100)
    expect(shownInViewer()).toContain('/f6/2048')
    swipe(100, 300)
    expect(shownInViewer()).toContain('/f5/2048')
    swipe(100, 120)
    expect(shownInViewer()).toContain('/f5/2048')

    fireEvent.click(within(viewer()).getByRole('button', { name: 'Đóng' }))
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('loads a video only after a click', () => {
    const { container } = show([testVideo('v')])
    expect(container.querySelector('video')).toBeNull()
    expect(container.innerHTML).not.toContain('720.mp4')

    fireEvent.click(screen.getByRole('button', { name: /^Phát video/ }))

    expect(container.querySelector('video')!.getAttribute('src')).toContain('720.mp4')
  })

  it('plays a video that is one of many in the viewer, again only on a click', () => {
    const { container } = show([testFile('a'), testVideo('v')])
    expect(container.innerHTML).not.toContain('720.mp4')

    fireEvent.click(screen.getByRole('button', { name: /^Xem video 2 trên 2/ }))
    expect(viewer().querySelector('video')).toBeNull()
    fireEvent.click(within(viewer()).getByRole('button', { name: /^Phát video/ }))
    expect(viewer().querySelector('video')!.getAttribute('src')).toContain('720.mp4')
  })

  it('takes the new link when the old one has expired', async () => {
    const fresh = testFile('a', { large: 'https://cdn/a/2048.jpg?s=2' })
    const items = [testFile('a')]
    const view = show(items)
    renew.mockImplementation(async () => {
      view.rerender(<PostMedia items={[fresh]} renew={renew} />)
      return { attachments: [fresh] }
    })
    fireEvent.click(screen.getByRole('button', { name: 'Xem ảnh' }))

    await act(async () => fireEvent.error(viewer().querySelector('img')!))

    expect(renew).toHaveBeenCalledTimes(1)
    expect(shownInViewer()).toBe('https://cdn/a/2048.jpg?s=2')
  })
})
