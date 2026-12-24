import { Component, createRef, type ReactNode } from 'react'

interface Props {
  /** Tăng mỗi lần người dùng gửi, khung nhảy xuống đáy. */
  sent: number
  onNearTop: () => void
  children: ReactNode
}

type Snapshot = { focused: boolean; anchor?: { row: Element; top: number } }

/** Khung cuộn của tin nhắn. Là class vì chỉ getSnapshotBeforeUpdate đo được vị trí ngay trước
 *  khi DOM đổi; đo tay để không phụ thuộc CSS scroll anchoring (Safari không có). */
export class ScrollArea extends Component<Props> {
  private box = createRef<HTMLDivElement>()
  private content = createRef<HTMLDivElement>()
  private atBottom = true
  private resize?: ResizeObserver

  private toBottom() {
    const box = this.box.current!
    box.scrollTop = box.scrollHeight
  }

  componentDidMount() {
    this.toBottom()
    // Ô soạn cao lên, phông tải xong, xoay máy: đang ở đáy thì ở lại đáy.
    if (typeof ResizeObserver === 'undefined') return
    this.resize = new ResizeObserver(() => this.atBottom && this.toBottom())
    this.resize.observe(this.box.current!)
    this.resize.observe(this.content.current!)
  }

  componentWillUnmount() {
    this.resize?.disconnect()
  }

  getSnapshotBeforeUpdate(previous: Props): Snapshot {
    const box = this.box.current!
    const focused = box.contains(document.activeElement)
    if (previous.sent !== this.props.sent) return { focused }
    if (box.scrollHeight - box.scrollTop - box.clientHeight < 4) return { focused }
    const top = box.getBoundingClientRect().top
    const row = [...box.querySelectorAll('[data-anchor]')].find(
      (it) => it.getBoundingClientRect().bottom > top,
    )
    return { focused, anchor: row && { row, top: row.getBoundingClientRect().top } }
  }

  componentDidUpdate(_: Props, __: unknown, { focused, anchor }: Snapshot) {
    const box = this.box.current!
    if (!anchor) this.toBottom()
    else if (anchor.row.isConnected) {
      box.scrollTop += anchor.row.getBoundingClientRect().top - anchor.top
    }
    // Nút vừa biến mất thì tiêu điểm ở lại trong khung.
    if (focused && document.activeElement === document.body) box.focus({ preventScroll: true })
  }

  private scrolled = () => {
    const box = this.box.current!
    this.atBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 4
    if (box.scrollTop < box.clientHeight / 4) this.props.onNearTop()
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
