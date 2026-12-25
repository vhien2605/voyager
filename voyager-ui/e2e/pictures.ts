import { crc32, deflateSync } from 'node:zlib'
import { expect, type Page } from '@playwright/test'

/** Ảnh dùng cho test được tạo tại chỗ, không để file ảnh nào trong repo. */
export interface Upload {
  name: string
  mimeType: string
  buffer: Buffer
}

/** Ảnh JPEG có đánh số, vẽ bằng canvas trong trang. `step`: mỗi ảnh rộng hơn ảnh trước. */
export async function numbered(page: Page, count: number, width = 640, height = 480, step = 0) {
  const urls = await page.evaluate(
    ({ count, width, height, step }) =>
      Array.from({ length: count }, (_, i) => {
        const canvas = document.createElement('canvas')
        Object.assign(canvas, { width: width + step * i, height })
        const draw = canvas.getContext('2d')!
        draw.fillStyle = `hsl(${i * 36} 70% 40%)`
        draw.fillRect(0, 0, width, height)
        draw.fillStyle = 'white'
        draw.font = `bold ${height / 2}px sans-serif`
        draw.textAlign = 'center'
        draw.textBaseline = 'middle'
        draw.fillText(String(i + 1), width / 2, height / 2)
        return canvas.toDataURL('image/jpeg')
      }),
    { count, width, height, step },
  )
  return urls.map((url, i): Upload => ({
    name: `anh-${i + 1}.jpg`,
    mimeType: 'image/jpeg',
    buffer: Buffer.from(url.split(',')[1], 'base64'),
  }))
}

/** PNG xám một màu; 10000 x 6000 là 60 megapixel mà file chỉ vài chục KB. */
export function bigPng(width: number, height: number): Upload {
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type), data])
    const out = Buffer.alloc(body.length + 8)
    out.writeUInt32BE(data.length, 0)
    body.copy(out, 4)
    out.writeUInt32BE(crc32(body), body.length + 4)
    return out
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header[8] = 8
  const rows = Buffer.alloc((width + 1) * height)
  return {
    name: 'to.png',
    mimeType: 'image/png',
    buffer: Buffer.concat([
      Buffer.from('89504e470d0a1a0a', 'hex'),
      chunk('IHDR', header),
      chunk('IDAT', deflateSync(rows)),
      chunk('IEND', Buffer.alloc(0)),
    ]),
  }
}

/** Ảnh thật được độn thêm cho đủ số byte. */
export const padded = (picture: Upload, size: number): Upload => ({
  ...picture,
  name: 'nang.jpg',
  buffer: Buffer.concat([picture.buffer, Buffer.alloc(size - picture.buffer.length)]),
})

/** PDF đổi đuôi jpg. */
export const fakeJpg: Upload = {
  name: 'hoa-don.jpg',
  mimeType: 'image/jpeg',
  buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF\n'),
}

export const tray = (page: Page) => page.getByRole('group', { name: 'Ảnh sắp gửi' })
export const column = (page: Page) => page.getByRole('region', { name: 'Ảnh và video đã gửi' })
export const viewer = (page: Page) => page.getByRole('dialog', { name: 'Xem ảnh' })
/** Ảnh đã tải xong trong một vùng. */
export const loadedPictures = (page: Page, selector: string) =>
  page
    .locator(`${selector} img[data-picture]`)
    .evaluateAll((all) =>
      (all as HTMLImageElement[])
        .filter((it) => it.complete && it.naturalWidth > 0)
        .map((it) => it.src),
    )

export async function choosePictures(page: Page, files: Upload[]) {
  await page.locator('input[type="file"]').setInputFiles(files)
}

export async function sendPictures(page: Page, files: Upload[], text = '') {
  await choosePictures(page, files)
  if (text) await page.getByRole('textbox', { name: 'Tin nhắn' }).fill(text)
  await page.getByRole('button', { name: 'Gửi' }).click()
  await expect(tray(page)).toHaveCount(0)
  await expect(page.getByRole('progressbar', { name: 'Tải ảnh lên' })).toHaveCount(0, {
    timeout: 60_000,
  })
}
