import type { PublicProfile } from '@/types/api'
import { cn } from '@/utils/cn'

export function PersonAvatar({
  person,
  className,
}: {
  person: Pick<PublicProfile, 'displayName' | 'avatar'>
  className: string
}) {
  return (
    <span
      className={cn(
        'grid shrink-0 place-items-center overflow-hidden rounded-full bg-pc font-display font-bold text-primary shadow-soft',
        className,
      )}
    >
      {person.avatar.url128 ? (
        <img
          src={person.avatar.url128}
          alt={`Ảnh của ${person.displayName}`}
          className="size-full object-cover"
        />
      ) : (
        <span aria-hidden>{person.displayName.trim().charAt(0).toUpperCase()}</span>
      )}
    </span>
  )
}
