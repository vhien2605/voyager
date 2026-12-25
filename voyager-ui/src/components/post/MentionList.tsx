import { useEffect, useLayoutEffect, useRef, type RefObject } from 'react'
import { ChatAvatar } from '@/components/chat/ChatAvatar'
import type { ChatPerson } from '@/types/api'
import { cn } from '@/utils/cn'
import { personName } from '@/utils/chat'

const GAP = 4

/**
 * Danh sách gợi ý ngay dưới chỗ đang gõ, hết chỗ thì lật lên trên. `fixed` để hộp thoại hay vùng
 * cuộn bên ngoài không cắt mất.
 */
export function MentionList({
  id,
  people,
  active,
  anchor,
  onChoose,
}: {
  id: string
  people: ChatPerson[]
  active: number
  /** Vị trí của `@` đang gõ. */
  anchor: RefObject<HTMLElement | null>
  onChoose: (person: ChatPerson) => void
}) {
  const box = useRef<HTMLUListElement>(null)

  useLayoutEffect(() => {
    const place = () => {
      const list = box.current!
      const at = anchor.current!.getBoundingClientRect()
      const width = document.documentElement.clientWidth
      // Bàn phím ảo che phần dưới: tính theo phần còn thấy.
      const height = window.visualViewport?.height ?? window.innerHeight
      const below = at.bottom + GAP
      const fits = below + list.offsetHeight <= height
      list.style.top = `${fits ? below : Math.max(GAP, at.top - GAP - list.offsetHeight)}px`
      list.style.left = `${Math.max(GAP, Math.min(at.left, width - list.offsetWidth - GAP))}px`
    }
    place()
    window.addEventListener('scroll', place, true)
    window.addEventListener('resize', place)
    return () => {
      window.removeEventListener('scroll', place, true)
      window.removeEventListener('resize', place)
    }
  })

  useEffect(() => {
    box.current!.children[active]?.scrollIntoView?.({ block: 'nearest' })
  }, [active])

  return (
    <ul
      ref={box}
      id={id}
      role="listbox"
      aria-label="Gợi ý nhắc tên"
      // Giữ con trỏ ở ô chữ khi bấm hay cuộn danh sách.
      onMouseDown={(event) => event.preventDefault()}
      className="fixed z-50 max-h-[min(16rem,40dvh)] w-[min(18rem,calc(100vw-1rem))] overflow-y-auto overscroll-contain rounded-3xl border border-line bg-white p-2 shadow-card"
    >
      {people.map((person, index) => (
        <li
          key={person.userId}
          id={`${id}-${index}`}
          role="option"
          aria-selected={index === active}
          onClick={() => onChoose(person)}
          className={cn(
            'flex cursor-pointer items-center gap-3 rounded-2xl p-2 hover:bg-canvas',
            index === active && 'bg-canvas',
          )}
        >
          <span aria-hidden className="flex">
            <ChatAvatar person={person} size={8} />
          </span>
          <span className="min-w-0 text-sm">
            <bdi className="block truncate font-semibold">{personName(person)}</bdi>
            {person.username && (
              <span className="block truncate text-ink-2">@{person.username}</span>
            )}
          </span>
        </li>
      ))}
    </ul>
  )
}
