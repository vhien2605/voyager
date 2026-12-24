import {
  useEffect,
  useState,
  useSyncExternalStore,
  type FocusEvent,
  type KeyboardEvent,
  type PointerEvent,
} from 'react'

/** Giữ ngón tay chừng này thì hiện nút; xê quá chừng kia là đang cuộn hay chọn chữ. */
const HOLD = 500
const SLIP = 10

const rowOf = (target: EventTarget) => (target as Element).closest<HTMLElement>('li[data-row]')

const seqOf = (target: EventTarget) => {
  const row = rowOf(target)
  return row ? Number(row.dataset.row) : undefined
}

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
      set({ pointed: seqOf(event.target), held: undefined, lead: 'pointer' })
    },
    onPointerLeave: (event: PointerEvent) => {
      if (event.pointerType !== 'touch') set({ pointed: undefined })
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
      if (finger && Math.hypot(event.clientX - finger.x, event.clientY - finger.y) > SLIP) release()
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
      const seq = seqOf(event.target)
      if (seq === undefined || shiftKey || ctrlKey || altKey || metaKey) return
      event.preventDefault()
      const all = [...event.currentTarget.querySelectorAll<HTMLElement>('[data-seq]')]
      const here = all.findIndex((it) => it.dataset.seq === String(seq))
      const to = { ArrowUp: here - 1, ArrowDown: here + 1, Home: 0, End: all.length - 1 }
      all[to[key as keyof typeof to]]?.focus()
    },
  }

  return {
    handlers,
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
