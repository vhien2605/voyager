import { cn } from '@/utils/cn'

/** Ảnh nhỏ của một người trong chuyến đi; chưa có ảnh thì hiện chữ đầu của tên. */
export function PersonFace({
  name,
  avatarUrl,
  className,
}: {
  name: string
  avatarUrl: string | null
  className?: string
}) {
  return (
    <span
      className={cn(
        'grid size-9 shrink-0 place-items-center overflow-hidden rounded-full bg-pc font-display text-sm font-bold text-primary',
        className,
      )}
    >
      {avatarUrl ? (
        <img src={avatarUrl} alt={`Ảnh của ${name}`} className="size-full object-cover" />
      ) : (
        <span aria-hidden>{name.replace(/^@/, '').charAt(0).toUpperCase()}</span>
      )}
    </span>
  )
}
