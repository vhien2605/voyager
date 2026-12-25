import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fakePictures } from '@/pages/Messages/testHarness'
import { checkPicture, MAX_BYTES, refuseByFile } from '@/utils/pictures'

vi.mock('@/services/messageService', () => ({ messageService: {} }))

let pictures: ReturnType<typeof fakePictures>
beforeEach(() => {
  pictures = fakePictures()
})
afterEach(() => vi.unstubAllGlobals())

const check = (file: File) => checkPicture(file, URL.createObjectURL(file))

describe('kiểm file trước khi tải', () => {
  it('takes JPEG, PNG and WebP, refuses other types', () => {
    for (const type of ['image/jpeg', 'image/png', 'image/webp']) {
      expect(refuseByFile(pictures.file('a', { type }))).toBeUndefined()
    }
    for (const type of ['image/gif', 'application/pdf', 'video/mp4', '']) {
      expect(refuseByFile(pictures.file('a', { type }))).toBe('Chỉ nhận ảnh JPG, PNG hoặc WebP')
    }
  })

  it('takes exactly 10 MiB and refuses one byte more', () => {
    expect(MAX_BYTES).toBe(10 * 1024 * 1024)
    expect(refuseByFile(pictures.file('a', { size: MAX_BYTES }))).toBeUndefined()
    expect(refuseByFile(pictures.file('b', { size: MAX_BYTES + 1 }))).toBe('Quá 10 MB')
  })

  it('takes exactly 52,000,000 pixels and refuses more', async () => {
    expect(await check(pictures.file('a', { width: 8000, height: 6500 }))).toEqual({
      width: 8000,
      height: 6500,
    })
    expect(await check(pictures.file('b', { width: 8000, height: 6501 }))).toEqual({
      reason: 'Quá 52 triệu điểm ảnh',
    })
  })

  it('refuses a file the browser cannot read as a picture', async () => {
    expect(await check(pictures.file('hoa-don.jpg', { broken: true }))).toEqual({
      reason: 'Không đọc được ảnh này',
    })
  })
})
