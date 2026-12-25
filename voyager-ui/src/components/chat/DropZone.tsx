import { useState, type DragEvent, type ReactNode } from 'react'

// Kéo chữ hay link thì để nguyên cho trình duyệt.
const hasFiles = (event: DragEvent) => event.dataTransfer.types.includes('Files')

/** Cả khung chat nhận file kéo vào. Trạng thái "đang kéo" nằm ở đây nên không vẽ lại tin nào. */
export function DropZone({
  onFiles,
  children,
}: {
  /** Không có khi ô soạn đang khoá. */
  onFiles?: (files: File[]) => void
  children: ReactNode
}) {
  const [over, setOver] = useState(false)

  const dragOver = (event: DragEvent) => {
    if (!hasFiles(event)) return
    // Cả khi không nhận: để mặc thì trình duyệt mở file thay cho trang này.
    event.preventDefault()
    if (!onFiles) event.dataTransfer.dropEffect = 'none'
    else setOver(true)
  }

  return (
    <div
      className="relative flex min-h-0 flex-1 flex-col"
      onDragOver={dragOver}
      onDragLeave={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setOver(false)
      }}
      onDrop={(event) => {
        if (!hasFiles(event)) return
        event.preventDefault()
        setOver(false)
        onFiles?.([...event.dataTransfer.files])
      }}
    >
      {children}
      {over && (
        <div className="pointer-events-none absolute inset-2 z-20 grid place-items-center rounded-3xl border-4 border-dashed border-primary bg-white/90 font-display text-lg font-bold text-primary">
          Thả ảnh hoặc video vào đây
        </div>
      )}
    </div>
  )
}
