import {
  useId,
  useImperativeHandle,
  useLayoutEffect,
  useRef,
  useState,
  type ComponentProps,
  type KeyboardEvent,
  type RefObject,
} from 'react'
import { MentionList } from '@/components/post/MentionList'
import { useMentionPeople } from '@/hooks/useMentionPeople'
import type { ChatPerson } from '@/types/api'
import { cn } from '@/utils/cn'
import { mentionAt, queryAt, typeInto, viewOf, type Draft } from '@/utils/mentions'

type Props = Omit<ComponentProps<'textarea'>, 'value' | 'onChange' | 'ref'> & {
  value: Draft
  onChange: (next: Draft) => void
  /** Bài đã có: gợi ý thêm người đang có trong bài. */
  postId?: string
  /** Kích thước, lề trong và bo góc, dùng chung cho ô chữ và lớp tô tên ở dưới. */
  boxClassName: string
  wrapperClassName?: string
  inputRef?: RefObject<HTMLTextAreaElement | null>
}

/**
 * Ô chữ nhắc tên được: người viết thấy tên, giá trị là chữ thô `@[n]` kèm người. Gõ `@` thì hiện
 * gợi ý. Tên đã chọn được tô bằng một lớp chữ trong suốt nằm dưới ô.
 */
export function MentionField({
  value,
  onChange,
  postId,
  boxClassName,
  wrapperClassName,
  className,
  inputRef,
  onKeyDown,
  ...rest
}: Props) {
  const { text, spans } = viewOf(value)
  const [caret, setCaret] = useState(0)
  const [focused, setFocused] = useState(true)
  /** `@` đã bấm Esc: không mở lại cho chính nó. */
  const [dismissed, setDismissed] = useState<number>()
  const [picked, setPicked] = useState({ of: '', index: 0 })
  const field = useRef<HTMLTextAreaElement>(null)
  const layer = useRef<HTMLDivElement>(null)
  const anchor = useRef<HTMLSpanElement>(null)
  const placeCaret = useRef<number>(undefined)
  const id = useId()
  useImperativeHandle(inputRef, () => field.current!, [])

  const found = rest.readOnly ? undefined : queryAt(value, Math.min(caret, text.length))
  const asked = found && focused && found.at !== dismissed ? found : undefined
  const people = useMentionPeople(asked?.query, postId)
  const open = !!asked && people.length > 0
  // Đổi chữ đang tìm thì chọn lại từ đầu.
  const of = `${asked?.at}:${asked?.query}`
  const active = picked.of === of ? Math.min(picked.index, people.length - 1) : 0

  useLayoutEffect(() => {
    if (placeCaret.current === undefined) return
    field.current!.setSelectionRange(placeCaret.current, placeCaret.current)
    placeCaret.current = undefined
  })

  const choose = (person: ChatPerson) => {
    const next = mentionAt(value, asked!.at, caret, person)
    const span = viewOf(next).spans.findLast((it) => it.start === asked!.at)!
    placeCaret.current = span.end + 1
    setCaret(span.end + 1)
    onChange(next)
  }

  const key = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    // Phím của bộ gõ tiếng Việt không phải của danh sách.
    if (open && !event.nativeEvent.isComposing && event.keyCode !== 229) {
      const step = { ArrowDown: 1, ArrowUp: -1 }[event.key]
      const chosen = event.key === 'Enter' || (event.key === 'Tab' && !event.shiftKey)
      if (step || chosen || event.key === 'Escape') {
        // Chặn cả việc đóng hộp thoại, gửi bình luận hay rời ô.
        event.preventDefault()
        if (step) setPicked({ of, index: (active + step + people.length) % people.length })
        else if (chosen) choose(people[active])
        else setDismissed(asked.at)
        return
      }
    }
    onKeyDown?.(event)
  }

  // Cắt chữ ở các mép tên và ở `@` đang gõ.
  const edges = [
    ...new Set([0, text.length, ...spans.flatMap((it) => [it.start, it.end]), asked?.at ?? 0]),
  ].sort((a, b) => a - b)

  return (
    <div data-value={text} className={cn('relative', wrapperClassName)}>
      <div
        ref={layer}
        aria-hidden
        dir="auto"
        className={cn(
          boxClassName,
          'pointer-events-none absolute inset-0 overflow-hidden border-transparent whitespace-pre-wrap text-transparent [scrollbar-gutter:stable]',
        )}
      >
        {edges.map((start, index) => (
          <span
            key={start}
            ref={start === asked?.at ? anchor : undefined}
            className={
              spans.some((it) => start >= it.start && start < it.end) ? 'rounded bg-pc' : undefined
            }
          >
            {text.slice(start, edges[index + 1])}
          </span>
        ))}{' '}
      </div>
      <textarea
        {...rest}
        ref={field}
        value={text}
        aria-autocomplete="list"
        aria-controls={open ? id : undefined}
        aria-activedescendant={open ? `${id}-${active}` : undefined}
        onChange={(event) => {
          const { value: next, selectionStart } = event.target
          setCaret(selectionStart)
          const after = typeInto(value, next, selectionStart)
          // Xoá `@` thì lần gõ `@` sau lại mở.
          if (dismissed !== undefined && next[dismissed] !== '@') setDismissed(undefined)
          onChange(after)
        }}
        onSelect={(event) => setCaret(event.currentTarget.selectionStart)}
        onFocus={() => setFocused(true)}
        onBlur={() => setFocused(false)}
        onScroll={(event) => {
          layer.current!.scrollTop = event.currentTarget.scrollTop
        }}
        onKeyDown={key}
        className={cn(boxClassName, 'relative bg-transparent [scrollbar-gutter:stable]', className)}
      />
      {open && (
        <MentionList id={id} people={people} active={active} anchor={anchor} onChoose={choose} />
      )}
    </div>
  )
}
