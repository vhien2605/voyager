import { useCallback, useEffect, useRef, useState } from 'react'
import type { LocalPicture } from '@/contexts/chatStore'
import { checkPicture, MAX_PICTURES, refuseByFile } from '@/utils/pictures'
import { checkVideo, isVideo, refuseVideo } from '@/utils/video'

const ONE_KIND = 'Mỗi tin chỉ có ảnh hoặc một video'

export interface TrayPicture {
  key: number
  name: string
  file: File
  url: string
  /** Có khi đã kiểm xong. Video không đọc được thì cỡ là 0. */
  size?: { width: number; height: number; durationMs?: number }
}

export interface Tray {
  pictures: TrayPicture[]
  refused: { key: number; name: string; reason: string }[]
  /** Có ảnh không được thêm vì đã đủ số. */
  full: boolean
}

/** Bài viết trộn được ảnh với một video; `count`, `video` là những gì bài đã có sẵn. */
export interface PostRoom {
  count: number
  video: boolean
  /** Bình luận: chỉ một mục, và phải là ảnh. */
  single?: boolean
}

const EMPTY: Tray = { pictures: [], refused: [], full: false }
let keys = 0

/** Các ảnh đang chờ gửi của bản nháp. Object URL thuộc về khay cho tới khi `take` giao đi. */
export function useTray(post?: PostRoom) {
  const [tray, setTray] = useState(EMPTY)
  const latest = useRef(EMPTY)
  const room = useRef(post)
  useEffect(() => {
    room.current = post
  })
  const change = useCallback((next: (old: Tray) => Tray) => {
    latest.current = next(latest.current)
    setTray(latest.current)
  }, [])

  const add = useCallback(
    (files: File[]) => {
      for (const file of files) {
        const key = ++keys
        const { name } = file
        const video = isVideo(file)
        const held = latest.current.pictures
        const hasVideo = held.some((it) => isVideo(it.file)) || room.current?.video
        // Trong tin nhắn một video đi một mình; bài chỉ cấm video thứ hai.
        const spare = !!room.current?.single && held.length + room.current.count > 0
        const mixed = room.current?.single
          ? (video && 'Bình luận chỉ kèm được ảnh') || (spare && 'Mỗi bình luận chỉ kèm một ảnh')
          : room.current
            ? video && hasVideo && 'Mỗi bài chỉ có một video'
            : held.length > 0 && (video || hasVideo) && ONE_KIND
        // Bình luận không nhận video nên không cần kiểm gì thêm về video.
        const own =
          room.current?.single && video ? undefined : video ? refuseVideo(file) : refuseByFile(file)
        const reason = own ?? mixed
        if (reason) {
          change((old) => ({ ...old, refused: [...old.refused, { key, name, reason }] }))
          continue
        }
        if (latest.current.pictures.length + (room.current?.count ?? 0) >= MAX_PICTURES) {
          change((old) => ({ ...old, full: true }))
          continue
        }
        const url = URL.createObjectURL(file)
        change((old) => ({ ...old, pictures: [...old.pictures, { key, name, file, url }] }))
        void (video ? checkVideo(url) : checkPicture(file, url)).then((found) => {
          // Đã bị bỏ hay đã gửi trong lúc chờ.
          if (!latest.current.pictures.some((it) => it.key === key)) return
          if ('reason' in found) {
            URL.revokeObjectURL(url)
            change((old) => ({
              ...old,
              pictures: old.pictures.filter((it) => it.key !== key),
              refused: [...old.refused, { key, name, reason: found.reason }],
            }))
          } else {
            change((old) => ({
              ...old,
              pictures: old.pictures.map((it) => (it.key === key ? { ...it, size: found } : it)),
            }))
          }
        })
      }
    },
    [change],
  )

  const remove = useCallback(
    (key: number) => {
      const found = latest.current.pictures.find((it) => it.key === key)
      if (found) URL.revokeObjectURL(found.url)
      change((old) => ({
        pictures: old.pictures.filter((it) => it.key !== key),
        refused: old.refused.filter((it) => it.key !== key),
        full: old.full && !found,
      }))
    },
    [change],
  )

  /** Giao các ảnh cho kho để gửi; khay trống lại. */
  const take = useCallback((): LocalPicture[] => {
    const taken = latest.current.pictures.map(({ file, url, size }) => ({ file, url, ...size! }))
    change(() => EMPTY)
    return taken
  }, [change])

  // Rời cuộc trò chuyện là bỏ bản nháp.
  useEffect(() => () => latest.current.pictures.forEach((it) => URL.revokeObjectURL(it.url)), [])

  return { tray, checking: tray.pictures.some((it) => !it.size), add, remove, take }
}
