import type { PublicProfile } from '@/types/api'
import { cn } from '@/utils/cn'

/** Đơn vị spacing của Tailwind: ô `size-16` rộng 16 × 0.25 = 4rem. */
const SIZES = {
  4: 'size-4',
  6: 'size-6',
  8: 'size-8',
  10: 'size-10',
  12: 'size-12',
  13: 'size-13',
  14: 'size-14',
  15: 'size-15',
  16: 'size-16',
  20: 'size-20',
  36: 'size-36',
}

type Files = PublicProfile['avatar']

/** Ảnh đại diện vuông, rộng khoảng `rem`; trình duyệt tự chọn file 128 hay 512
 *  theo bề rộng đó và mật độ điểm ảnh. Người gọi lo trường hợp không có file nào. */
export function AvatarImage({ files, rem, alt }: { files: Files; rem: number; alt: string }) {
  const { url128, url512 } = files
  return (
    <img
      // `sizes` không hiểu rem của cỡ gốc co giãn, nên lặp lại công thức ở styles/tokens.css.
      sizes={url128 && url512 ? `calc(${rem} * clamp(14px, 0.4vw + 1.1vh, 22px))` : undefined}
      srcSet={url128 && url512 ? `${url128} 128w, ${url512} 512w` : undefined}
      src={url128 ?? url512 ?? undefined}
      alt={alt}
      className="size-full object-cover"
    />
  )
}

export function PersonAvatar({
  person,
  size,
  className,
}: {
  person: Pick<PublicProfile, 'displayName' | 'avatar'>
  size: keyof typeof SIZES
  className?: string
}) {
  return (
    <span
      className={cn(
        'grid shrink-0 place-items-center overflow-hidden rounded-full bg-pc font-display font-bold text-primary shadow-soft',
        SIZES[size],
        className,
      )}
    >
      {person.avatar.url128 || person.avatar.url512 ? (
        <AvatarImage files={person.avatar} rem={size / 4} alt={`Ảnh của ${person.displayName}`} />
      ) : (
        <span aria-hidden>{person.displayName.trim().charAt(0).toUpperCase()}</span>
      )}
    </span>
  )
}
