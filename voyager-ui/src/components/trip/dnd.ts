import type { Announcements, ScreenReaderInstructions } from '@dnd-kit/core'

const titleOf = (data: unknown) =>
  (data as { activity?: { title: string } } | undefined)?.activity?.title ?? 'Hoạt động'

const placeOf = (data: unknown) => (data as { label?: string } | undefined)?.label ?? 'vị trí mới'

/** Lời đọc tiếng Việt cho trình đọc màn hình khi kéo bằng bàn phím (NFR-005). */
export const DND_ACCESSIBILITY: {
  screenReaderInstructions: ScreenReaderInstructions
  announcements: Announcements
} = {
  screenReaderInstructions: {
    draggable:
      'Nhấn Space hoặc Enter để nhấc hoạt động, dùng phím mũi tên để di chuyển, nhấn Space hoặc Enter lần nữa để thả, Esc để huỷ.',
  },
  announcements: {
    onDragStart: ({ active }) => `Đã nhấc ${titleOf(active.data.current)}.`,
    onDragOver: ({ active, over }) =>
      over
        ? `${titleOf(active.data.current)} ở ${placeOf(over.data.current)}.`
        : `${titleOf(active.data.current)} không ở vùng thả nào.`,
    onDragEnd: ({ active, over }) =>
      over
        ? `Đã thả ${titleOf(active.data.current)} vào ${placeOf(over.data.current)}.`
        : `Đã thả ${titleOf(active.data.current)}, không đổi chỗ.`,
    onDragCancel: ({ active }) => `Đã huỷ kéo ${titleOf(active.data.current)}.`,
  },
}

/** `transform` CSS của phần tử đang kéo (chỉ dịch, không co giãn). */
export const translate = (transform: { x: number; y: number } | null) =>
  transform ? `translate3d(${transform.x}px, ${transform.y}px, 0)` : undefined
