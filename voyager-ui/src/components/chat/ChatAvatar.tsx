import { PersonAvatar } from '@/components/common/PersonAvatar'
import type { ChatPerson } from '@/types/api'
import { cn } from '@/utils/cn'

/** Chữ trong ô 1rem và 1.5rem. */
const SMALL = 'text-[0.625rem]'

/** Không có tên (khoá, không lấy được) thì chỉ hiện biểu tượng, không hiện ảnh. */
export function ChatAvatar({
  person,
  size,
}: {
  person?: ChatPerson
  size: 4 | 6 | 8 | 10 | 13 | 16 | 20
}) {
  if (person?.displayName) {
    return (
      <PersonAvatar
        person={{ displayName: person.displayName, avatar: person.avatar }}
        size={size}
        className={size <= 6 ? SMALL : undefined}
      />
    )
  }
  return (
    <span
      aria-hidden
      className={cn(
        'grid shrink-0 place-items-center rounded-full bg-pc text-primary',
        {
          4: 'size-4',
          6: 'size-6',
          8: 'size-8',
          10: 'size-10',
          13: 'size-13',
          16: 'size-16',
          20: 'size-20',
        }[size],
      )}
    >
      {/* Cỡ chữ của biểu tượng đặt ngoài @layer nên lớp tiện ích phải có `!`. */}
      <span className={cn('material-symbols-outlined', size <= 6 && 'text-[0.625rem]!')}>
        person
      </span>
    </span>
  )
}

/** Ảnh của một nhóm: ảnh hai thành viên chồng chéo. Chỉ để nhìn, tên nhóm luôn đứng cạnh. */
export function GroupAvatar({
  people = [],
  size = 10,
}: {
  people?: ChatPerson[]
  size?: 10 | 13 | 20
}) {
  const face = ({ 10: 6, 13: 8, 20: 13 } as const)[size]
  return (
    <span
      data-faces
      aria-hidden
      className={cn(
        'relative block shrink-0',
        { 10: 'size-10', 13: 'size-13', 20: 'size-20' }[size],
      )}
    >
      <span className="absolute bottom-0 left-0 z-[1] flex rounded-full ring-2 ring-white">
        <ChatAvatar person={people[0]} size={face} />
      </span>
      <span className="absolute top-0 right-0 flex">
        <ChatAvatar person={people[1]} size={face} />
      </span>
    </span>
  )
}
