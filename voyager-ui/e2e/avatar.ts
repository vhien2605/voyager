import { expect, type Locator } from '@playwright/test'

/** Ảnh đại diện đang hiện lấy một trong hai file, và mỗi file đúng cỡ điểm ảnh.
 *  Không đo naturalWidth của thẻ img: có srcset thì trình duyệt chia nó theo mật độ. */
export async function expectAvatarFiles(picture: Locator) {
  const shown = await picture.evaluate(async (img: HTMLImageElement) => {
    await img.decode()
    return { src: img.getAttribute('src'), srcset: img.srcset, current: img.currentSrc }
  })
  const found = /^(\S+) 128w, (\S+) 512w$/.exec(shown.srcset)
  expect(found, `srcset: ${shown.srcset}`).not.toBeNull()
  const [, url128, url512] = found!
  expect(shown.src).toBe(url128)
  expect([url128, url512]).toContain(shown.current)

  for (const [url, size] of [
    [url128, 128],
    [url512, 512],
  ] as const) {
    // Image mới không có srcset nên naturalWidth là số điểm ảnh thật của file.
    const pixels = await picture.evaluate(async (_, address) => {
      const file = new Image()
      file.src = address
      await file.decode()
      return [file.naturalWidth, file.naturalHeight]
    }, url)
    expect(pixels, url).toEqual([size, size])
  }
}
