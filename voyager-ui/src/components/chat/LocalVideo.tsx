import { useState } from 'react'
import { sizeText } from '@/utils/video'

/** Video còn trên máy: hình đầu của nó, không đọc được thì biểu tượng kèm tên và cỡ. */
export function LocalVideo({
  file,
  url,
  width,
}: {
  file: File
  url: string
  /** 0: đã kiểm và không đọc được. */
  width?: number
}) {
  const [broken, setBroken] = useState(false)
  if (broken || width === 0) {
    return (
      <span className="flex size-full flex-col items-center justify-center p-1 text-center text-xs text-ink-2">
        <span aria-hidden className="material-symbols-outlined">
          movie
        </span>
        <span className="max-w-full truncate">
          <bdi>{file.name}</bdi>
        </span>
        <span>{sizeText(file.size)}</span>
      </span>
    )
  }
  return (
    <video
      // `#t`: Safari trên điện thoại mới vẽ hình đầu.
      src={`${url}#t=0.001`}
      muted
      playsInline
      preload="metadata"
      tabIndex={-1}
      aria-label={file.name}
      onError={() => setBroken(true)}
      className="pointer-events-none size-full rounded-2xl object-contain"
    />
  )
}
