/** jsdom không có IntersectionObserver. Bản giả dùng chung: mặc định mọi phần tử đều nằm trong
 *  khung nhìn; test đổi bằng `IntersectionObserver.show(...)` (xem `src` nào cần). */
type InView = (target: Element) => boolean

const everything: InView = () => true
let inView = everything
const observers = new Set<FakeIntersectionObserver>()

class FakeIntersectionObserver {
  private targets = new Set<Element>()
  private callback: IntersectionObserverCallback

  constructor(callback: IntersectionObserverCallback) {
    this.callback = callback
    observers.add(this)
  }

  static show(next: InView = everything) {
    inView = next
    observers.forEach((it) => it.emit([...it.targets]))
  }

  observe(target: Element) {
    this.targets.add(target)
    queueMicrotask(() => this.targets.has(target) && this.emit([target]))
  }

  unobserve(target: Element) {
    this.targets.delete(target)
  }

  disconnect() {
    this.targets.clear()
    observers.delete(this)
  }

  private emit(targets: Element[]) {
    const entries = targets.map((target) => ({ target, isIntersecting: inView(target) }))
    if (entries.length) this.callback(entries as IntersectionObserverEntry[], this as never)
  }
}

if (typeof window !== 'undefined') {
  window.IntersectionObserver = FakeIntersectionObserver as never
}

// jsdom chưa có showModal/close của <dialog>.
if (typeof HTMLDialogElement !== 'undefined' && !HTMLDialogElement.prototype.showModal) {
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute('open', '')
  }
  HTMLDialogElement.prototype.close = function () {
    this.removeAttribute('open')
  }
}
