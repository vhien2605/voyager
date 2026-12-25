import { Component, createRef, type ReactNode } from 'react'

interface Props {
  /** Tăng mỗi lần người dùng gửi hoặc bấm tới tin mới, khung nhảy xuống đáy. */
  sent: number
  onNearTop: () => void
  /** `false` khi cửa sổ chưa tới tin mới nhất: nối thêm ở dưới không được kéo người đọc theo. */
  stick?: boolean
  /** Người đọc đang ở gần mép dưới. */
  onNearBottom?: () => void
  /** Người đọc vừa cuộn về tới đáy. */
  onBottom?: () => void
  /** `seq` lớn nhất của các tin đang hiện trong khung. */
  onSeen?: (seq: number) => void
  children: ReactNode
}

type Snapshot = { focused: boolean; bottom: boolean; anchor?: { row: Element; top: number } }

/** Khung cuộn của tin nhắn. Là class vì chỉ getSnapshotBeforeUpdate đo được vị trí ngay trước
 *  khi DOM đổi; đo tay để không phụ thuộc CSS scroll anchoring (Safari không có). */
export class ScrollArea extends Component<Props> {
  private box = createRef<HTMLDivElement>()
  private content = createRef<HTMLDivElement>()
  private atBottom = true
  private resize?: ResizeObserver
  // Theo dõi từng tin bằng IntersectionObserver: không phải đo cả danh sách ở mỗi lần cuộn.
  private seen?: IntersectionObserver
  private watched = new WeakSet<Element>()
  private inView = new Set<HTMLElement>()

  private watch() {
    this.box.current!.querySelectorAll('[data-seq]').forEach((row) => {
      if (this.watched.has(row)) return
      this.watched.add(row)
      this.seen!.observe(row)
    })
  }

  /** Bảng thông tin che khung chat ở màn hẹp thì chưa tính là đã thấy. */
  visible() {
    return this.box.current?.checkVisibility?.({ visibilityProperty: true }) !== false
  }

  /** Báo lại tin đang hiện, ví dụ khi quay lại tab. */
  report() {
    if (!this.box.current || !this.visible()) return
    let highest = 0
    this.inView.forEach((row) => {
      if (!row.isConnected) this.inView.delete(row)
      else highest = Math.max(highest, Number(row.dataset.seq))
    })
    if (highest) this.props.onSeen?.(highest)
  }

  isAtBottom() {
    const box = this.box.current
    return !box || box.scrollHeight - box.scrollTop - box.clientHeight < 4
  }

  private firstVisible() {
    const box = this.box.current!
    const top = box.getBoundingClientRect().top
    return [...box.querySelectorAll<HTMLElement>('[data-anchor]')].find(
      (it) => it.getBoundingClientRect().bottom > top,
    )
  }

  /** `seq` của tin đang đọc (đầu khung). */
  reading() {
    const seq = Number(this.firstVisible()?.dataset.seq)
    return seq || undefined
  }

  /** Đưa một tin vào giữa khung. */
  reveal(row: Element) {
    row.scrollIntoView?.({ block: 'center' })
    this.atBottom = this.isAtBottom()
  }

  private toBottom() {
    const box = this.box.current!
    box.scrollTop = box.scrollHeight
  }

  componentDidMount() {
    // StrictMode gắn lại sau khi `reveal` đã đưa tới một tin: giữ chỗ đó.
    if (this.atBottom) this.toBottom()
    this.seen = new IntersectionObserver(
      (entries) => {
        for (const { target, isIntersecting } of entries) {
          if (isIntersecting) this.inView.add(target as HTMLElement)
          else this.inView.delete(target as HTMLElement)
        }
        this.report()
      },
      { root: this.box.current },
    )
    this.watched = new WeakSet()
    this.watch()
    // Ô soạn cao lên, phông tải xong, xoay máy: đang ở đáy thì ở lại đáy.
    if (typeof ResizeObserver === 'undefined') return
    this.resize = new ResizeObserver(
      () => this.atBottom && this.props.stick !== false && this.toBottom(),
    )
    this.resize.observe(this.box.current!)
    this.resize.observe(this.content.current!)
  }

  componentWillUnmount() {
    this.resize?.disconnect()
    this.seen?.disconnect()
    this.inView.clear()
  }

  getSnapshotBeforeUpdate(previous: Props): Snapshot {
    const box = this.box.current!
    const focused = box.contains(document.activeElement)
    const bottom =
      previous.sent !== this.props.sent || (previous.stick !== false && this.isAtBottom())
    const row = bottom ? undefined : this.firstVisible()
    return { focused, bottom, anchor: row && { row, top: row.getBoundingClientRect().top } }
  }

  componentDidUpdate(_: Props, __: unknown, { focused, bottom, anchor }: Snapshot) {
    const box = this.box.current!
    if (bottom) this.toBottom()
    else if (anchor?.row.isConnected) {
      box.scrollTop += anchor.row.getBoundingClientRect().top - anchor.top
    }
    this.atBottom = this.isAtBottom()
    this.watch()
    // Nút vừa biến mất thì tiêu điểm ở lại trong khung.
    if (focused && document.activeElement === document.body) box.focus({ preventScroll: true })
  }

  private scrolled = () => {
    const box = this.box.current!
    const was = this.atBottom
    this.atBottom = this.isAtBottom()
    if (this.atBottom && !was) this.props.onBottom?.()
    if (box.scrollTop < box.clientHeight / 4) this.props.onNearTop()
    if (box.scrollHeight - box.scrollTop - box.clientHeight < box.clientHeight / 4) {
      this.props.onNearBottom?.()
    }
  }

  render() {
    return (
      <div
        ref={this.box}
        data-testid="scroll"
        role="region"
        aria-label="Nội dung cuộc trò chuyện"
        tabIndex={0}
        onScroll={this.scrolled}
        className="relative min-h-0 flex-1 overflow-x-hidden overflow-y-auto [overflow-anchor:none] focus-visible:shadow-[inset_0_0_0_2px_var(--color-primary)] focus-visible:outline-none"
      >
        <div ref={this.content} className="flex min-h-full flex-col justify-end p-3 md:p-4">
          {this.props.children}
        </div>
      </div>
    )
  }
}
