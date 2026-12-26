import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { PostDialog } from '@/components/post/PostDialog'
import { post } from '@/components/post/testComments'

vi.mock('@/components/post/PostCard', () => ({
  PostCard: ({ onComment, onRemove }: { onComment?: () => void; onRemove: () => void }) => (
    <>
      <button type="button" onClick={onComment}>
        Bình luận
      </button>
      <button type="button" onClick={onRemove}>
        Đã xoá bài
      </button>
    </>
  ),
}))
vi.mock('@/components/post/Comments', () => ({
  Comments: ({ onGone }: { onGone: () => void }) => (
    <>
      <form
        ref={(form) => {
          const field = form?.querySelector('textarea')
          if (field) field.oninput = () => form!.toggleAttribute('data-unsent', !!field.value)
        }}
      >
        <textarea data-comment-field aria-label="Viết bình luận" />
      </form>
      <button type="button" onClick={onGone}>
        mất bài
      </button>
      <dialog open aria-label="hộp con" />
    </>
  ),
}))

const change = vi.fn()
const remove = vi.fn()
const close = vi.fn()
const open = (value = post()) =>
  render(<PostDialog post={value} onChange={change} onRemove={remove} onClose={close} />)
const press = (name: string) => fireEvent.click(screen.getByRole('button', { name }))
const field = () => screen.getByRole('textbox', { name: 'Viết bình luận' })
const box = () => screen.getByRole('dialog', { name: 'Bài viết của Chủ Bài' })

describe('PostDialog', () => {
  beforeEach(() => vi.resetAllMocks())
  afterEach(cleanup)

  it('names the author, starts in the field and holds the page still', () => {
    const { unmount } = open()
    expect(box()).toBeTruthy()
    expect(document.activeElement).toBe(field())
    expect(document.documentElement.style.overflow).toBe('hidden')
    unmount()
    expect(document.documentElement.style.overflow).toBe('')
  })

  it('the button of the card puts the cursor into the field', () => {
    open()
    screen.getByRole('button', { name: 'Đóng' }).focus()
    press('Bình luận')
    expect(document.activeElement).toBe(field())
  })

  it('closes by its button and by Escape, not when a box inside is cancelled', () => {
    open()
    fireEvent(
      screen.getByRole('dialog', { name: 'hộp con' }),
      new Event('cancel', { bubbles: false, cancelable: true }),
    )
    expect(close).not.toHaveBeenCalled()
    fireEvent(box(), new Event('cancel', { cancelable: true }))
    press('Đóng')
    expect(close).toHaveBeenCalledTimes(2)
  })

  const write = () => fireEvent.input(field(), { target: { value: 'đang viết' } })

  it.each([
    ['its button', () => press('Đóng')],
    ['Escape', () => fireEvent(box(), new Event('cancel', { cancelable: true }))],
  ])('asks before throwing away a half-written comment (%s)', (_, leave) => {
    open()
    write()
    leave()
    expect(close).not.toHaveBeenCalled()
    expect(screen.getByRole('dialog', { name: 'Bỏ bình luận đang viết?' })).toBeTruthy()

    press('Viết tiếp')
    expect(screen.queryByRole('dialog', { name: 'Bỏ bình luận đang viết?' })).toBeNull()
    expect((field() as HTMLTextAreaElement).value).toBe('đang viết')
    leave()
    press('Bỏ bình luận')
    expect(close).toHaveBeenCalledTimes(1)
  })

  it('opens again and asks when the browser closes it over a half-written comment', () => {
    open()
    const dialog = box() as HTMLDialogElement
    write()
    // jsdom không tự bắn `close` khi hộp đóng.
    dialog.close()
    fireEvent(dialog, new Event('close'))

    expect(dialog.open).toBe(true)
    expect(screen.getByRole('dialog', { name: 'Bỏ bình luận đang viết?' })).toBeTruthy()
    expect(close).not.toHaveBeenCalled()
  })

  it('puts the question back above the box when the browser closes both', () => {
    open()
    const dialog = box() as HTMLDialogElement
    write()
    press('Đóng')
    const ask = () => screen.getByRole('dialog', { name: 'Bỏ bình luận đang viết?' })
    const first = ask()
    dialog.close()
    fireEvent(dialog, new Event('close'))

    // Hộp bài vừa mở lại nằm trên cùng: câu hỏi phải mở lại sau nó, không nằm khuất bên dưới.
    expect(ask()).not.toBe(first)
  })

  it('returns the focus to where it was opened', () => {
    const opener = document.body.appendChild(document.createElement('button'))
    opener.focus()
    const { unmount } = open()
    unmount()
    expect(document.activeElement).toBe(opener)
    opener.remove()
  })

  it('a post that is gone: says so, then removes it on closing', () => {
    open()
    press('mất bài')
    expect(screen.getByRole('status').textContent).toBe('Bài viết không còn xem được')
    expect(screen.queryByRole('textbox')).toBeNull()
    expect(remove).not.toHaveBeenCalled()
    press('Đóng')
    expect(remove).toHaveBeenCalled()
    expect(close).toHaveBeenCalled()
  })

  it('a post deleted from its card closes the box', () => {
    open()
    press('Đã xoá bài')
    expect(remove).toHaveBeenCalled()
    expect(close).toHaveBeenCalled()
  })
})
