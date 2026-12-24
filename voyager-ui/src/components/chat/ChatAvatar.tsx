import { PersonAvatar } from '@/components/common/PersonAvatar'
import type { ChatPerson } from '@/types/api'
import { cn } from '@/utils/cn'

/** Không có tên (khoá, không lấy được) thì chỉ hiện biểu tượng, không hiện ảnh. */
export function ChatAvatar({ person, size }: { person?: ChatPerson; size: 8 | 10 | 16 }) {
  if (person?.displayName) {
    return (
      <PersonAvatar
        person={{ displayName: person.displayName, avatar: person.avatar }}
        size={size}
      />
    )
  }
  return (
    <span
      aria-hidden
      className={cn(
        'grid shrink-0 place-items-center rounded-full bg-pc text-primary',
        { 8: 'size-8', 10: 'size-10', 16: 'size-16' }[size],
      )}
    >
      <span className="material-symbols-outlined">person</span>
    </span>
  )
}
