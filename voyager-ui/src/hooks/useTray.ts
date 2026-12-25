import { useCallback, useEffect, useRef, useState } from 'react'
import type { LocalPicture } from '@/contexts/chatStore'
import { checkPicture, MAX_PICTURES, refuseByFile } from '@/utils/pictures'

export interface TrayPicture {
  key: number
  name: string
  file: File
  url: string
  /** Có khi đã kiểm xong. */
  size?: { width: number; height: number }
}

export interface Tray {
  pictures: TrayPicture[]
  refused: { key: number; name: string; reason: string }[]
  /** Có ảnh không được thêm vì đã đủ số. */
  full: boolean
}

const EMPTY: Tray = { pictures: [], refused: [], full: false }
let keys = 0

/** Các ảnh đang chờ gửi của bản nháp. Object URL thuộc về khay cho tới khi `take` giao đi. */
export function useTray() {
  const [tray, setTray] = useState(EMPTY)
  const latest = useRef(EMPTY)
  const change = useCallback((next: (old: Tray) => Tray) => {
    latest.current = next(latest.current)
    setTray(latest.current)
  }, [])

  const add = useCallback(
    (files: File[]) => {
      for (const file of files) {
        const key = ++keys
        const { name } = file
        const reason = refuseByFile(file)
        if (reason) {
          change((old) => ({ ...old, refused: [...old.refused, { key, name, reason }] }))
          continue
        }
        if (latest.current.pictures.length >= MAX_PICTURES) {
          change((old) => ({ ...old, full: true }))
          continue
        }
        const url = URL.createObjectURL(file)
        change((old) => ({ ...old, pictures: [...old.pictures, { key, name, file, url }] }))
        void checkPicture(file, url).then((found) => {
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
