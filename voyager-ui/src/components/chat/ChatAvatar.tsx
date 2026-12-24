import { PersonAvatar } from '@/components/common/PersonAvatar'
import type { ChatPerson } from '@/types/api'
import { cn } from '@/utils/cn'

/** Chữ trong ô 1rem. */
const SMALL = 'text-[0.625rem]'

/** Không có tên (khoá, không lấy được) thì chỉ hiện biểu tượng, không hiện ảnh. */
export function ChatAvatar({ person, size }: { person?: ChatPerson; size: 4 | 8 | 10 | 16 }) {
  if (person?.displayName) {
    return (
      <PersonAvatar
        person={{ displayName: person.displayName, avatar: person.avatar }}
        size={size}
        className={size === 4 ? SMALL : undefined}
      />
    )
  }
  return (
    <span
      aria-hidden
      className={cn(
        'grid shrink-0 place-items-center rounded-full bg-pc text-primary',
        { 4: 'size-4', 8: 'size-8', 10: 'size-10', 16: 'size-16' }[size],
      )}
    >
      {/* Cỡ chữ của biểu tượng đặt ngoài @layer nên lớp tiện ích phải có `!`. */}
      <span className={cn('material-symbols-outlined', size === 4 && 'text-[0.625rem]!')}>
        person
      </span>
    </span>
  )
}
