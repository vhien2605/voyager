import type { ReactionKind } from '@/types/post'

/** Sáu cảm xúc theo thứ tự hiện trên hàng chọn. */
export const REACTIONS: { kind: ReactionKind; name: string; emoji: string; colour: string }[] = [
  { kind: 'LIKE', name: 'Thích', emoji: '👍', colour: 'text-primary' },
  { kind: 'LOVE', name: 'Yêu thích', emoji: '❤️', colour: 'text-danger' },
  { kind: 'HAHA', name: 'Haha', emoji: '😆', colour: 'text-amber-700' },
  { kind: 'WOW', name: 'Wow', emoji: '😮', colour: 'text-amber-700' },
  { kind: 'SAD', name: 'Buồn', emoji: '😢', colour: 'text-amber-700' },
  { kind: 'ANGRY', name: 'Phẫn nộ', emoji: '😡', colour: 'text-orange-700' },
]

export const reactionOf = (kind: ReactionKind) => REACTIONS.find((it) => it.kind === kind)!
