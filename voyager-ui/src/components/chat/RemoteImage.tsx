import { useLayoutEffect, useRef, useState, type ImgHTMLAttributes } from 'react'
import { cn } from '@/utils/cn'

const path = (url: string) => url.split('?')[0]

/** Ảnh lấy từ CDN bằng link ký sẵn. Đã tải được thì link mới cùng đường dẫn không tải lại. Hỏng
 *  thì xin link mới một lần; vẫn hỏng mới báo. Không xét hạn bằng đồng hồ của máy. */
export function RemoteImage({
  url,
  renew,
  onLoaded,
  hidden,
  tabIndex,
  className,
  ...image
}: Omit<ImgHTMLAttributes<HTMLImageElement>, 'src' | 'hidden'> & {
  url: string
  /** Lấy lại tin để có link mới; trả giá trị rỗng khi không lấy được. */
  renew: () => Promise<unknown>
  onLoaded?: () => void
  /** Đang tải ngầm dưới ảnh trên máy. */
  hidden?: boolean
  /** Của nút "Thử lại". */
  tabIndex?: number
}) {
  const [loaded, setLoaded] = useState<string>()
  const [state, setState] = useState<'ok' | 'asking' | 'again' | 'failed'>('ok')
  /** Tăng thì `<img>` được tạo lại, để thử đúng link cũ thêm một lần. */
  const [round, setRound] = useState(0)
  const src = loaded && path(loaded) === path(url) ? loaded : url

  const ask = () =>
    void renew().then((found) => {
      setRound((it) => it + 1)
      setState(found ? 'again' : 'failed')
    })

  const error = () => {
    setLoaded(undefined)
    // Link cũ đã tải từng được, giờ hỏng: thử link mới đang có trước.
    if (loaded && loaded !== url) return
    if (state === 'again') return setState('failed')
    if (state !== 'ok') return
    setState('asking')
    ask()
  }

  // Nút "Thử lại" biến mất khi có link mới: tiêu điểm sang thứ thay chỗ nó.
  const box = useRef<HTMLSpanElement>(null)
  const retried = useRef(false)
  useLayoutEffect(() => {
    if (state === 'failed' || !retried.current) return
    retried.current = false
    if (document.activeElement !== document.body) return
    const holder = box.current?.closest('li, dialog')
    const next =
      box.current?.parentElement?.querySelector<HTMLElement>('button') ??
      holder?.querySelector<HTMLElement>('[data-safe], [data-seq]')
    next?.focus()
  }, [state])

  return (
    <span ref={box} className="contents">
      {state === 'failed' ? (
        <span className="absolute inset-0 z-10 flex flex-col items-center justify-center gap-1 bg-canvas p-1 text-center text-xs text-ink">
          <span>Chưa tải được ảnh</span>
          <button
            type="button"
            tabIndex={tabIndex}
            onClick={() => {
              retried.current = true
              ask()
            }}
            className="cursor-pointer rounded-full px-3 py-1 font-display font-bold text-primary hover:bg-pc focus-visible:shadow-focus focus-visible:outline-none"
          >
            Thử lại
          </button>
        </span>
      ) : (
        <img
          key={round}
          {...image}
          src={src}
          data-picture={hidden ? undefined : true}
          className={cn(className, hidden && 'absolute inset-0 opacity-0')}
          onLoad={() => {
            setLoaded(src)
            setState('ok')
            onLoaded?.()
          }}
          onError={error}
        />
      )}
    </span>
  )
}
