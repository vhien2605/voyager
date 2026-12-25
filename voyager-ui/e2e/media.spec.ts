import { expect, test, type Browser, type Page } from '@playwright/test'
import { invite, register } from './people'
import {
  bigPng,
  choosePictures,
  column,
  fakeJpg,
  loadedPictures,
  numbered,
  padded,
  sendPictures,
  tray,
  viewer,
} from './pictures'

/** Cần cả stack: community-service, media-worker, RustFS và CDN. */
const WIDTHS = [390, 900, 1366, 1920, 2560]
const READY = 30_000

interface Person {
  page: Page
  name: string
  username: string
}

async function newPerson(page: Page, firstName: string): Promise<Person> {
  await register(page, firstName)
  const username = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  return { page, name: `${firstName} Nguyen`, username }
}

/** Hai người bạn, cả hai đang mở cuộc trò chuyện của họ. */
async function chatting(page: Page, browser: Browser) {
  const an = await newPerson(page, 'An')
  const binh = await newPerson(await (await browser.newContext()).newPage(), 'Binh')
  await invite(an.page, binh.username)
  await binh.page.goto(`/u/${an.username}`)
  await binh.page.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(binh.page.getByRole('button', { name: 'Bạn bè', exact: true })).toBeVisible()
  for (const [me, other] of [
    [an, binh],
    [binh, an],
  ]) {
    await me.page.goto(`/u/${other.username}`)
    await me.page.getByRole('button', { name: 'Nhắn tin' }).click()
    await expect(me.page.getByRole('textbox', { name: 'Tin nhắn' })).toBeVisible()
  }
  return [an, binh] as const
}

const region = (page: Page) => page.getByRole('region', { name: 'Nội dung cuộc trò chuyện' })
const rows = (page: Page) => region(page).locator('li[data-row]')
const inMessages = (page: Page) => loadedPictures(page, '[data-testid="scroll"]')
const inColumn = (page: Page) => loadedPictures(page, '#chat-info')
const openInfo = (page: Page) =>
  page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' }).click()

test('TC-020 mười ảnh tới đúng thứ tự, file sai bị từ chối, huỷ và gửi lại', async ({
  page,
  browser,
}) => {
  test.setTimeout(300_000)
  const [an, binh] = await chatting(page, browser)
  const ten = await numbered(an.page, 10, 640, 480, 16)

  await choosePictures(an.page, [
    padded(ten[0], 11 * 1024 * 1024),
    fakeJpg,
    bigPng(10_000, 6_000),
    ten[0],
  ])
  await expect(tray(an.page)).toContainText('nang.jpg: Quá 10 MB')
  await expect(tray(an.page)).toContainText('hoa-don.jpg: Không đọc được ảnh này')
  await expect(tray(an.page)).toContainText('to.png: Quá 52 triệu điểm ảnh')
  await expect(tray(an.page).locator('img')).toHaveCount(1)
  await an.page.getByRole('button', { name: 'Bỏ ảnh 1' }).click()

  await sendPictures(an.page, ten)
  await expect(rows(binh.page)).toHaveCount(1)
  await expect.poll(async () => (await inMessages(binh.page)).length, { timeout: READY }).toBe(10)
  // Đúng thứ tự: ảnh thứ i rộng hơn ảnh đầu 16 * i điểm ảnh, và ảnh nhỏ không bị phóng to.
  const widths = await rows(binh.page)
    .locator('img[data-picture]')
    .evaluateAll((all) => all.map((it) => Number(it.getAttribute('width'))))
  expect(widths).toEqual(Array.from({ length: 10 }, (_, i) => 640 + 16 * i))

  // Huỷ khi đang tải: không có tin nào.
  let release!: () => void
  const held = new Promise<void>((done) => (release = done))
  await an.page.route(/X-Amz-Signature/, async (route) => {
    await held
    await route.abort()
  })
  await choosePictures(an.page, [ten[1]])
  await an.page.getByRole('button', { name: 'Gửi' }).click()
  await expect(an.page.getByRole('progressbar', { name: 'Tải ảnh lên' })).toBeVisible()
  await an.page.getByRole('button', { name: 'Huỷ' }).click()
  release()
  await expect(rows(an.page)).toHaveCount(1)
  await an.page.unroute(/X-Amz-Signature/)

  // Ngắt mạng ở file thứ hai rồi gửi lại: đúng một tin.
  let puts = 0
  await an.page.route(/X-Amz-Signature/, (route) =>
    route.request().method() === 'PUT' && ++puts === 2 ? route.abort() : route.continue(),
  )
  await choosePictures(an.page, ten.slice(2, 5))
  await an.page.getByRole('button', { name: 'Gửi' }).click()
  await expect(an.page.getByText('Chưa gửi được.', { exact: true })).toBeVisible()
  await an.page.getByRole('button', { name: 'Gửi lại' }).click()
  await expect(rows(binh.page)).toHaveCount(2)
  await expect.poll(async () => (await inMessages(binh.page)).length, { timeout: READY }).toBe(13)
  expect(puts).toBe(4)
  await an.page.unroute(/X-Amz-Signature/)

  // Link hỏng (như đã hết hạn): app tự lấy link mới, ảnh lớn vẫn mở được.
  let refused = 0
  await binh.page.route(/\/voyager-chat\/.*2048\.jpg/, (route) =>
    refused++ ? route.continue() : route.fulfill({ status: 403 }),
  )
  await rows(binh.page).last().getByRole('button', { name: 'Xem ảnh 1 trên 3' }).click()
  await expect
    .poll(async () => (await loadedPictures(binh.page, 'dialog')).length, { timeout: READY })
    .toBe(1)
  expect(refused).toBeGreaterThan(1)
})

test('TC-024 ảnh hỏng báo lỗi kèm lý do, ảnh khác hiện, không tải lại trang', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await chatting(page, browser)
  await binh.page.evaluate(() => Object.assign(window, { notReloaded: true }))
  const [first, second, third] = await numbered(an.page, 3)
  // Trình duyệt đọc được phần đầu, media-worker thấy file bị cụt.
  const cut = { ...second, buffer: second.buffer.subarray(0, second.buffer.length / 2) }

  await sendPictures(an.page, [first, cut, third])

  await expect(rows(binh.page)).toContainText('Không đọc được ảnh này', { timeout: READY })
  await expect.poll(async () => (await inMessages(binh.page)).length, { timeout: READY }).toBe(2)
  expect(await binh.page.evaluate(() => 'notReloaded' in window), 'trang bị tải lại').toBe(true)
})

test('TC-040 cột Ảnh đã gửi: đủ, mới nhất trước, tới tin gốc, thu hồi thì biến', async ({
  page,
  browser,
}) => {
  test.setTimeout(600_000)
  const [an, binh] = await chatting(page, browser)
  await openInfo(binh.page)
  await expect(column(binh.page)).toContainText('Chưa có ảnh nào trong cuộc trò chuyện này.')
  await binh.page.getByRole('button', { name: 'Đóng thông tin' }).click()

  const ten = await numbered(an.page, 10, 320, 240)
  await sendPictures(an.page, ten.slice(0, 5), 'năm ảnh')
  await sendPictures(an.page, ten.slice(0, 2), 'sẽ thu hồi')
  await sendPictures(an.page, ten)
  await sendPictures(an.page, ten)
  await sendPictures(an.page, ten.slice(0, 8))
  await expect(region(an.page).getByText('Ảnh đang được xử lý')).toHaveCount(0, {
    timeout: 120_000,
  })
  await region(an.page).getByText('sẽ thu hồi', { exact: true }).hover()
  await an.page.getByRole('button', { name: 'Thu hồi', exact: true }).click()
  await an.page.getByRole('dialog').getByRole('button', { name: 'Thu hồi', exact: true }).click()

  await openInfo(binh.page)
  const cells = column(binh.page).getByRole('listitem')
  await expect
    .poll(async () => {
      await binh.page.locator('#chat-info').evaluate((box) => (box.scrollTop = box.scrollHeight))
      return cells.count()
    })
    .toBe(33)
  const sources = await inColumn(binh.page)
  expect(new Set(sources).size).toBe(sources.length)

  await column(binh.page).getByRole('button', { name: 'Xem ảnh 33 trên 33' }).click()
  await expect(viewer(binh.page)).toContainText('33 trên 33')
  await expect(viewer(binh.page)).toContainText(an.name)
  await viewer(binh.page).getByRole('button', { name: 'Tới tin nhắn' }).click()
  await expect(viewer(binh.page)).toHaveCount(0)
  await expect(region(binh.page).locator('[data-seq="1"]')).toBeFocused()

  await openInfo(binh.page)
  await region(an.page).getByText('năm ảnh', { exact: true }).scrollIntoViewIfNeeded()
  await region(an.page).getByText('năm ảnh', { exact: true }).hover()
  await an.page.getByRole('button', { name: 'Thu hồi', exact: true }).click()
  await an.page.getByRole('dialog').getByRole('button', { name: 'Thu hồi', exact: true }).click()
  await expect(cells).toHaveCount(28, { timeout: 2_000 })
})

async function noSideScroll(page: Page, screen: string) {
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
    `${screen}: cuộn ngang trang`,
  ).toBeLessThanOrEqual(0)
  expect(
    await region(page).evaluate((box) => box.scrollWidth - box.clientWidth),
    `${screen}: cuộn ngang khung tin`,
  ).toBeLessThanOrEqual(0)
}

async function inView(page: Page, name: string) {
  await expect(page.getByRole('button', { name, exact: true })).toBeInViewport({ ratio: 1 })
}

test('TC-037 và TC-042 khay, ảnh lớn và cột ảnh ở năm bề rộng, chỉ bằng bàn phím', async ({
  page,
  browser,
}) => {
  test.setTimeout(300_000)
  const [an, binh] = await chatting(page, browser)
  const ten = await numbered(an.page, 10)
  const composer = an.page.getByRole('textbox', { name: 'Tin nhắn' })

  for (const width of WIDTHS) {
    await an.page.setViewportSize({ width, height: 600 })
    // Chín ảnh và một file bị từ chối: mười nút bỏ.
    await choosePictures(an.page, [...ten.slice(0, 9), fakeJpg])
    await expect(tray(an.page)).toContainText('Không đọc được ảnh này')
    await noSideScroll(an.page, `khay ở ${width}`)
    await inView(an.page, 'Gửi')
    // Bỏ hết bằng bàn phím, tiêu điểm không rơi mất.
    await an.page.getByRole('button', { name: 'Bỏ ảnh 1' }).focus()
    for (let i = 0; i < 10; i++) await an.page.keyboard.press('Enter')
    await expect(tray(an.page)).toHaveCount(0)
    await expect(composer).toBeFocused()
  }

  await choosePictures(an.page, ten)
  await composer.press('Enter')
  await expect.poll(async () => (await inMessages(an.page)).length, { timeout: 60_000 }).toBe(10)
  await expect.poll(async () => (await inMessages(binh.page)).length, { timeout: 60_000 }).toBe(10)

  for (const width of WIDTHS) {
    await an.page.setViewportSize({ width, height: 600 })
    await noSideScroll(an.page, `mười ảnh ở ${width}`)
    const second = rows(an.page).getByRole('button', { name: 'Xem ảnh 2 trên 10' })
    await second.focus()
    await an.page.keyboard.press('Enter')
    await expect(viewer(an.page)).toContainText('2 trên 10')
    await an.page.keyboard.press('ArrowRight')
    await expect(viewer(an.page)).toContainText('3 trên 10')
    for (const name of ['Đóng', 'Ảnh trước', 'Ảnh sau']) await inView(an.page, name)
    const box = await viewer(an.page).locator('img').boundingBox()
    expect(box!.width).toBeLessThanOrEqual(width)
    expect(box!.height).toBeLessThanOrEqual(600)
    await an.page.keyboard.press('Escape')
    await expect(second).toBeFocused()

    // Từ 85rem cột luôn hiện; hẹp hơn thì mở bằng nút.
    const info = an.page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
    const narrow = await info.isVisible()
    if (narrow) {
      await info.focus()
      await an.page.keyboard.press('Enter')
    }
    await column(an.page).scrollIntoViewIfNeeded()
    await expect(column(an.page).getByRole('listitem')).toHaveCount(10)
    const cells = await column(an.page).getByRole('listitem').all()
    const tops = await Promise.all(cells.slice(0, 4).map(async (it) => (await it.boundingBox())!.y))
    expect(tops.filter((y) => Math.abs(y - tops[0]) < 1)).toHaveLength(3)
    await column(an.page).getByRole('button', { name: 'Xem ảnh 1 trên 10' }).focus()
    await an.page.keyboard.press('Enter')
    await expect(viewer(an.page)).toBeVisible()
    await an.page.keyboard.press('Escape')
    // Esc đóng ảnh lớn, cột vẫn còn.
    await expect(column(an.page).getByRole('button', { name: 'Xem ảnh 1 trên 10' })).toBeFocused()
    if (narrow) await an.page.keyboard.press('Escape')
  }
})
