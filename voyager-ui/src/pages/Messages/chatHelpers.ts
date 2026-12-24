/** Đồ dùng chung của test trả lời và thu hồi. */
import { act, fireEvent, screen, within } from '@testing-library/react'
import * as h from '@/pages/Messages/testHarness'

export function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((yes, no) => {
    resolve = yes
    reject = no
  })
  return { promise, resolve, reject }
}

export const scroll = () => screen.getByTestId('scroll')
export const composer = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Tin nhắn' })
export const bubble = (text: string) => {
  const found = h.bubbles().find((it) => it.textContent === text)
  if (!found) throw new Error(`không có bong bóng "${text}"`)
  return found
}
export const bubbleAt = (seq: number) => scroll().querySelector<HTMLElement>(`[data-seq="${seq}"]`)!
export const line = (seq: number) => bubbleAt(seq).closest('li')!
export const caption = (seq: number) => line(seq).querySelector('[data-caption]')?.textContent
export const quote = (seq: number) =>
  within(line(seq)).queryByRole('button', { name: /^Tới tin gốc: / })
/** Các nút của tin đang có trong khung, kèm seq của dòng chứa nó. */
export const actions = () =>
  within(scroll())
    .queryAllByRole('button', { name: /^(Trả lời|Thu hồi)$/ })
    .map((it) => {
      const seq = it.closest('li')!.querySelector('[data-seq]')!.getAttribute('data-seq')
      return `${seq} ${it.getAttribute('aria-label')}`
    })
export const hover = (seq: number) =>
  act(async () => void fireEvent.pointerOver(line(seq), { pointerType: 'mouse' }))
export const press = (element: Element, key: string) =>
  act(async () => void fireEvent.keyDown(element, { key }))
export const focus = (element: HTMLElement) => act(async () => element.focus())
export const click = (element: Element) => act(async () => void fireEvent.click(element))
/** Bấm nút `name` của tin `seq`: trỏ chuột vào trước để nút hiện. */
export async function choose(seq: number, name: 'Trả lời' | 'Thu hồi') {
  await hover(seq)
  await click(within(line(seq)).getByRole('button', { name }))
}
export const write = async (text: string) => {
  fireEvent.change(composer(), { target: { value: text } })
  fireEvent.keyDown(composer(), { key: 'Enter' })
  await h.settle()
}
export const newest = () =>
  screen.queryByRole('button', { name: /^(Tin nhắn mới|Tới tin mới nhất)$/ })
