import { expect, test, type Page } from '@playwright/test'

/** Quy tắc UI trong CONSTRAINTS.md: thích ứng theo cửa sổ, không vỡ layout. */
const SIZES = [
  [390, 844],
  [900, 1000],
  [1280, 600],
  [1366, 650],
  [1920, 950],
  [2560, 1300],
] as const

/* Phông đóng gói trong dự án: không trang nào, kể cả trang Keycloak, được gọi ra ngoài. */
const outside: string[] = []
test.beforeEach(({ page }) => {
  outside.length = 0
  page.on('request', (request) => {
    const url = new URL(request.url())
    if (url.protocol.startsWith('http') && url.hostname !== 'localhost') outside.push(url.href)
  })
})
test.afterEach(() => expect(outside, 'request ra ngoài localhost').toEqual([]))

/** Trạng thái các phông của trang đang mở. */
async function fontStatuses(page: Page) {
  return page.evaluate(async () => {
    await document.fonts.ready
    return [...document.fonts].map((font) => font.status)
  })
}

/** Đo màn đang mở ở mọi kích thước. Màn thêm mới thì gọi hàm này. */
async function expectAdaptive(page: Page, screen: string) {
  for (const [width, height] of SIZES) {
    await page.setViewportSize({ width, height })
    const overflow = await page.evaluate(() => ({
      x: document.documentElement.scrollWidth - innerWidth,
      y: document.documentElement.scrollHeight - innerHeight,
    }))
    const where = `${screen} ở ${width}x${height}`
    expect(overflow.x, `${where}: cuộn ngang`).toBeLessThanOrEqual(0)
    // Màn hẹp xếp một cột nên được cuộn dọc.
    if (width >= 1280) expect(overflow.y, `${where}: cuộn dọc`).toBeLessThanOrEqual(0)
  }
}

test('mọi màn hình thích ứng theo cửa sổ', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('button', { name: 'Đăng nhập' })).toBeVisible()
  await expectAdaptive(page, 'trang chủ')
  expect(await fontStatuses(page), 'phông ở trang chủ').toContain('loaded')
  expect(await fontStatuses(page), 'phông ở trang chủ').not.toContain('error')

  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.locator('#username')).toBeVisible()
  await expectAdaptive(page, 'đăng nhập')
  expect(await fontStatuses(page), 'phông ở đăng nhập').toContain('loaded')
  expect(await fontStatuses(page), 'phông ở đăng nhập').not.toContain('error')

  await page.getByRole('link', { name: 'Quên mật khẩu?' }).click()
  await expect(page.locator('#username')).toBeVisible()
  await expectAdaptive(page, 'quên mật khẩu')

  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await expect(page.locator('#email')).toBeVisible()
  await expectAdaptive(page, 'đăng ký')

  await page.locator('#email').fill(`adaptive-${Date.now()}@example.test`)
  for (const [id, value] of [
    ['password', 'matkhau123'],
    ['password-confirm', 'matkhau123'],
    ['firstName', 'An'],
    ['lastName', 'Nguyen'],
  ]) {
    await page.locator(`#${id}`).fill(value)
  }
  await page.locator('[type=submit]').click()
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await expect(page.getByRole('button', { name: 'Lưu hồ sơ' })).toBeVisible()
  await expectAdaptive(page, 'hồ sơ')

  await page.getByRole('link', { name: 'Sở thích và ngân sách' }).click()
  await expect(page.getByRole('button', { name: 'Lưu sở thích' })).toBeVisible()
  await expectAdaptive(page, 'sở thích')

  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('link', { name: 'Quyền dữ liệu cho AI' }).click()
  await expect(page.getByRole('checkbox', { name: /Ngân sách/ })).toBeVisible()
  await expectAdaptive(page, 'quyền AI')

  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('link', { name: 'Lịch sử' }).click()
  await expect(page.getByRole('heading', { name: 'Lịch sử hoạt động' })).toBeVisible()
  await expectAdaptive(page, 'lịch sử')

  await page.getByRole('link', { name: 'Bạn bè' }).click()
  await expect(page.getByText('Chưa có lời mời nào')).toBeVisible()
  // Công tắc trạng thái online nằm trong menu trái, hàng chip ở màn hẹp.
  const presence = page.getByRole('switch', { name: 'Hiện khi tôi đang online' })
  await expect(presence).toBeVisible()
  await expectAdaptive(page, 'lời mời kết bạn')
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(presence).toBeInViewport({ ratio: 1 })

  for (const list of ['Tất cả bạn bè', 'Đang theo dõi', 'Người theo dõi']) {
    await page.getByRole('link', { name: list }).click()
    await expect(page.getByRole('link', { name: 'Tìm bạn bè' })).toBeVisible()
    await expectAdaptive(page, list)
  }

  await page.getByRole('link', { name: 'Đã chặn' }).click()
  await expect(page.getByText('Bạn chưa chặn ai')).toBeVisible()
  await expectAdaptive(page, 'đã chặn')

  await page.getByRole('link', { name: 'Tìm người quen' }).click()
  await expect(page.getByText('Bạn muốn tìm ai?')).toBeVisible()
  await expectAdaptive(page, 'tìm người')

  await page.goto('/notifications')
  await expect(page.getByText('Chưa có thông báo nào')).toBeVisible()
  await expectAdaptive(page, 'thông báo')

  await page.getByRole('link', { name: 'Voyager' }).click()
  await expect(page.getByText('Chào An Nguyen,')).toBeVisible()
  await expectAdaptive(page, 'trang chủ khi đã đăng nhập')
})

test('phông biểu tượng không tải được thì chữ thay thế không đè lên nút khác', async ({ page }) => {
  let blocked = 0
  await page.route(/\.woff2(\?|$)/, (route) => {
    blocked += 1
    return route.abort()
  })
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page.locator('#email').fill(`phong-${Date.now()}@example.test`)
  for (const [id, value] of [
    ['password', 'matkhau123'],
    ['password-confirm', 'matkhau123'],
    ['firstName', 'An'],
    ['lastName', 'Nguyen'],
  ]) {
    await page.locator(`#${id}`).fill(value)
  }
  await page.locator('[type=submit]').click()
  await expect(page.getByRole('button', { name: /^Thông báo/ })).toBeVisible()
  for (const width of [900, 1280, 1920]) {
    await page.setViewportSize({ width, height: 720 })
    // trial: chỉ kiểm không có gì đè lên chỗ bấm.
    await page.getByRole('link', { name: 'An Nguyen' }).click({ trial: true, timeout: 5_000 })
    await page.getByRole('button', { name: /^Thông báo/ }).click({ trial: true, timeout: 5_000 })
  }
  expect(blocked, 'chưa chặn được file phông nào').toBeGreaterThan(0)
})

test('màn quản trị thích ứng theo cửa sổ', async ({ page }) => {
  test.skip(!process.env.SEED_PASSWORD, 'đặt SEED_PASSWORD như trong infra/.env')
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.locator('#username').fill('superadmin@voyager.test')
  await page.locator('#password').fill(process.env.SEED_PASSWORD!)
  await page.locator('[type=submit]').click()
  await page.getByRole('link', { name: 'Quản trị', exact: true }).click()
  await expect(page.getByRole('listitem').first()).toBeVisible()
  await expectAdaptive(page, 'quản trị')
  await page.setViewportSize({ width: 390, height: 844 })
  await page.screenshot({ path: 'test-results/quan-tri-390.png' })
})
