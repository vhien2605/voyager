import { useContext } from 'react'
import type { ReactNode } from 'react'
import { PresenceContext } from '@/contexts/presenceContext'
import { cn } from '@/utils/cn'

// Ảnh tròn: tâm chấm nằm đúng trên viền ở góc dưới phải. Ảnh vuông: nằm trong góc.
const PLACE = {
  round: 'right-[14.6%] bottom-[14.6%] translate-x-1/2 translate-y-1/2',
  square: 'right-[0.375rem] bottom-[0.375rem]',
}

/** Bọc ảnh của một người, thêm chấm xanh khi người bạn đó đang online. */
export function OnlineBadge({
  userId,
  shape = 'round',
  size = 'size-3.5',
  className,
  children,
}: {
  userId: string
  shape?: keyof typeof PLACE
  size?: string
  className?: string
  children: ReactNode
}) {
  const online = useContext(PresenceContext).has(userId)
  return (
    <span className={cn('relative block shrink-0', className)}>
      {children}
      {online && (
        <span
          role="img"
          aria-label="Đang online"
          title="Đang online"
          className={cn(
            'absolute rounded-full border-2 border-white bg-online',
            PLACE[shape],
            size,
          )}
        />
      )}
    </span>
  )
}
