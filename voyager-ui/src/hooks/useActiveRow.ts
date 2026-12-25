import {
  useEffect,
  useState,
  useSyncExternalStore,
  type FocusEvent,
  type KeyboardEvent,
  type PointerEvent,
} from 'react'

/** Giữ ngón tay chừng này thì hiện nút. */
const HOLD = 500
/** Chuột dừng trên một tin chừng này thì tin đó hiện nút: lăn hay rê nhanh thì hàng chục tin lướt qua. */
const REST = 80
/** Xê quá chừng này là chưa dừng: ngón tay đang cuộn hay chọn chữ, chuột đang đi. */
const SLIP = 10

const rowOf = (target: EventTarget) => (target as Element).closest<HTMLElement>('li[data-row]')

const seqOf = (target: EventTarget) => {
  const row = rowOf(target)
  return row ? Number(row.dataset.row) : undefined
}

const slipped = ({ clientX, clientY }: PointerEvent, from: { x: number; y: number }) =>
  Math.hypot(clientX - from.x, clientY - from.y) > SLIP

interface State {
  pointed?: number
  held?: number
  focused?: number
  /** Tiêu điểm đang ở trong danh sách: trên một tin, hay trên nút của nó. */
  within: false | 'row' | 'actions'
  /** Chuột hay tiêu điểm đổi sau cùng thì thắng. */
  lead: 'pointer' | 'focus'
}

/** Tin nào đang hiện nút, tin nào giữ điểm dừng Tab. Nằm ngoài state của React và từng dòng tự đọc:
 *  chuột đi qua hàng nghìn dòng mà cả danh sách vẽ lại thì cuộn giật hẳn. */
function createActiveRow() {
  let state: State = { within: false, lead: 'focus' }
  const listeners = new Set<() => void>()
  let finger: { x: number; y: number; timer: ReturnType<typeof setTimeout> } | undefined
  /** Vừa chạm bằng ngón tay: tiêu điểm do cú chạm không tính là "đang đứng ở tin". */
  let touched = false

  const set = (patch: Partial<State>) => {
    const keys = Object.keys(patch) as (keyof State)[]
    if (keys.every((key) => state[key] === patch[key])) return
    state = { ...state, ...patch }
    listeners.forEach((listener) => listener())
  }

  /** Tin nằm dưới chuột, và chỗ của chuột lần cuối. Nội dung cuộn dưới con chuột đứng yên thì trình duyệt
   *  cũng báo `pointerover`, nhưng đó không phải người dùng vừa dùng chuột. */
  let under: number | undefined
  let place: { x: number; y: number } | undefined
  /** Đang đợi chuột dừng, tính từ chỗ này. */
  let rest: { from: typeof place; timer: ReturnType<typeof setTimeout> } | undefined

  const settle = () => {
    clearTimeout(rest?.timer)
    set({ pointed: undefined })
    const timer = setTimeout(() => {
      rest = undefined
      set({ pointed: under })
    }, REST)
    rest = { from: place, timer }
  }

  /** Chuột thật sự được đưa đi thì nó thắng tiêu điểm. */
  const lead = ({ clientX: x, clientY: y }: PointerEvent) => {
    if (x === place?.x && y === place.y) return
    place = { x, y }
    set({ lead: 'pointer', held: undefined })
  }

  const active = () => {
    const { pointed, held, focused, within, lead } = state
    if (within === 'actions') return focused
    const kept = within ? focused : undefined
    return held ?? (lead === 'pointer' ? (pointed ?? kept) : within ? focused : pointed)
  }

  const release = () => {
    clearTimeout(finger?.timer)
    finger = undefined
  }

  const handlers = {
    onPointerOver: (event: PointerEvent) => {
      if (event.pointerType === 'touch') return
      lead(event)
      const seq = seqOf(event.target)
      if (seq === under) return
      under = seq
      settle()
    },
    onPointerLeave: (event: PointerEvent) => {
      if (event.pointerType === 'touch') return
      // Lần đợi còn chạy thì hết giờ cũng chẳng còn tin nào để hiện.
      under = undefined
      set({ pointed: undefined })
    },
    onWheel: () => {
      set({ lead: 'pointer' })
      settle()
    },
    onPointerDown: (event: PointerEvent) => {
      touched = event.pointerType === 'touch'
      release()
      const seq = seqOf(event.target)
      if (!touched || seq === undefined) return
      const timer = setTimeout(() => set({ held: seq }), HOLD)
      finger = { x: event.clientX, y: event.clientY, timer }
    },
    onPointerMove: (event: PointerEvent) => {
      if (event.pointerType !== 'touch') {
        lead(event)
        if (rest?.from && slipped(event, rest.from)) settle()
      } else if (finger && slipped(event, finger)) release()
    },
    onPointerUp: release,
    onPointerCancel: release,
    onFocus: (event: FocusEvent) => {
      const focused = seqOf(event.target) ?? state.focused
      if (touched) return set({ focused })
      const actions = (event.target as Element).closest('[data-actions]')
      set({
        focused,
        within: actions ? 'actions' : 'row',
        lead: 'focus',
        ...(actions ? {} : { held: undefined }),
      })
    },
    onBlur: (event: FocusEvent) => {
      if (!event.currentTarget.contains(event.relatedTarget as Node | null)) set({ within: false })
    },
    onKeyDown: (event: KeyboardEvent<HTMLElement>) => {
      const { key, shiftKey, ctrlKey, altKey, metaKey } = event
      if (!['ArrowUp', 'ArrowDown', 'Home', 'End'].includes(key)) return
      // Video đang giữ tiêu điểm thì phím mũi tên là của nó.
      if ((event.target as Element).tagName === 'VIDEO') return
      const seq = seqOf(event.target)
      if (seq === undefined || shiftKey || ctrlKey || altKey || metaKey) return
      event.preventDefault()
      const all = [...event.currentTarget.querySelectorAll<HTMLElement>('[data-seq][tabindex]')]
      const here = all.findIndex((it) => it.dataset.seq === String(seq))
      const to = { ArrowUp: here - 1, ArrowDown: here + 1, Home: 0, End: all.length - 1 }
      all[to[key as keyof typeof to]]?.focus()
    },
  }

  return {
    handlers,
    /** Thả tin đang giữ bằng ngón tay: chọn xong việc thì nút không nằm đè lên tin nữa. */
    letGo: () => set({ held: undefined }),
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => void listeners.delete(listener)
    },
    isActive: (seq: number) => active() === seq,
    /** `newest` giữ điểm dừng Tab khi chưa tin nào được đứng tới. */
    isStop: (seq: number, newest: boolean) =>
      state.focused === undefined ? newest : state.focused === seq,
    /** Tin đang giữ điểm dừng đã rời cửa sổ thì quên nó. */
    keep: (seqs: { seq: number }[]) => {
      if (!seqs.some((it) => it.seq === state.focused)) set({ focused: undefined })
    },
    /** Nghe ở cả trang; trả hàm gỡ. */
    listen: () => {
      const outside = (event: Event) => {
        const { held } = state
        if (held !== undefined && rowOf(event.target!)?.dataset.row !== String(held)) {
          set({ held: undefined })
        }
      }
      // Phím bấm ở bất cứ đâu đều cho thấy đang dùng bàn phím, cả khi Tab đi từ ngoài vào.
      const keyed = () => void (touched = false)
      document.addEventListener('pointerdown', outside)
      document.addEventListener('keydown', keyed, true)
      return () => {
        release()
        clearTimeout(rest?.timer)
        document.removeEventListener('pointerdown', outside)
        document.removeEventListener('keydown', keyed, true)
      }
    },
  }
}

export type ActiveRow = ReturnType<typeof createActiveRow>

export function useActiveRow() {
  const [rows] = useState(createActiveRow)
  useEffect(() => rows.listen(), [rows])
  return rows
}

/** Hai điều một dòng cần biết; đổi điều nào thì chỉ dòng đó vẽ lại. */
export function useRowState(rows: ActiveRow, seq: number | undefined, newest: boolean) {
  const active = useSyncExternalStore(rows.subscribe, () => seq !== undefined && rows.isActive(seq))
  const current = useSyncExternalStore(
    rows.subscribe,
    () => seq !== undefined && rows.isStop(seq, newest),
  )
  return { active, current }
}
