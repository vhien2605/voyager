import { expect, test, type Page } from '@playwright/test'

const PASSWORD = 'matkhau8'

async function register(page: Page, name: string) {
  const email = `social-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page.locator('#email').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.locator('#password-confirm').fill(PASSWORD)
  await page.locator('#firstName').fill(name)
  await page.locator('#lastName').fill('Nguyen')
  await page.locator('[type=submit]').click()
  await page.getByRole('link', { name: `${name} Nguyen` }).click()
  await expect(page.getByText(email)).toBeVisible()
}

test('TC-001 có sẵn @username, đổi được bằng bàn phím, lần sau phải chờ', async ({ page }) => {
  await register(page, 'An')
  await expect(page.getByText(/^@user_[a-z0-9]{10}$/)).toBeVisible()
  const wanted = `an.${Date.now()}`

  await page.getByRole('button', { name: 'Đổi @username' }).focus()
  await page.keyboard.press('Enter')
  await page.keyboard.type('1sai')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('alert')).toContainText('3 đến 30 ký tự')
  // Form đang mở và có lỗi vẫn không làm trang phải cuộn.
  for (const [width, height] of [
    [390, 844],
    [1280, 600],
    [2560, 1300],
  ]) {
    await page.setViewportSize({ width, height })
    const over = await page.evaluate(() => ({
      x: document.documentElement.scrollWidth - innerWidth,
      y: document.documentElement.scrollHeight - innerHeight,
    }))
    expect(over.x, `cuộn ngang ở ${width}`).toBeLessThanOrEqual(0)
    if (width >= 1280) expect(over.y, `cuộn dọc ở ${width}`).toBeLessThanOrEqual(0)
  }

  await page.getByLabel('@username mới').fill(wanted)
  await page.screenshot({ path: 'test-results/doi-username.png' })
  await page.keyboard.press('Enter')
  await expect(page.getByText(`@${wanted}`)).toBeVisible()
  await expect(page.getByText(/Đổi được từ/)).toBeVisible()

  await page.reload()
  await expect(page.getByText(`@${wanted}`)).toBeVisible()
  await page.getByRole('link', { name: 'Lịch sử' }).click()
  await expect(page.getByText('Đổi @username')).toBeVisible()
})

test('TC-001 tên người khác đang dùng thì báo rõ', async ({ page, browser }) => {
  const wanted = `binh.${Date.now()}`
  await register(page, 'Binh')
  await page.getByRole('button', { name: 'Đổi @username' }).click()
  await page.getByLabel('@username mới').fill(wanted)
  await page.getByRole('button', { name: 'Lưu tên' }).click()
  await expect(page.getByText(`@${wanted}`)).toBeVisible()

  const other = await (await browser.newContext()).newPage()
  await register(other, 'Chi')
  await other.getByRole('button', { name: 'Đổi @username' }).click()
  await other.getByLabel('@username mới').fill(wanted.toUpperCase())
  await other.getByRole('button', { name: 'Lưu tên' }).click()
  await expect(other.getByRole('alert')).toContainText('đã có người dùng')
})

test('TC-003 người lạ xem hồ sơ theo mức chủ hồ sơ chọn', async ({ page, browser }) => {
  await register(page, 'Dung')
  await page.getByLabel('Giới thiệu').fill('Thích đi biển')
  await page.getByRole('button', { name: 'Lưu hồ sơ' }).click()
  await expect(page.getByText('Đã lưu hồ sơ.')).toBeVisible()
  const name = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)

  const other = await (await browser.newContext()).newPage()
  await register(other, 'Em')
  await other.goto(`/u/${name}`)
  await expect(other.getByRole('heading', { name: 'Dung Nguyen' })).toBeVisible()
  await expect(other.getByText('Thích đi biển')).toBeVisible()

  await page.getByLabel('Ai xem được hồ sơ').selectOption('ONLY_ME')
  await expect(page.getByText('Đã đổi.')).toBeVisible()
  await other.reload()
  await expect(other.getByText(/giới hạn ai xem/)).toBeVisible()
  await expect(other.getByText('Thích đi biển')).toHaveCount(0)
  for (const width of [390, 900, 1366, 1920, 2560]) {
    await other.setViewportSize({ width, height: 844 })
    const over = await other.evaluate(() => document.documentElement.scrollWidth - innerWidth)
    expect(over, `cuộn ngang ở ${width}`).toBeLessThanOrEqual(0)
  }

  await other.goto('/u/khong.co.ai')
  await expect(other.getByRole('alert')).toHaveText('Không tìm thấy người dùng này.')
})

test('TC-004 hai tab cùng sửa hồ sơ thì tab cũ được báo, không ghi đè', async ({ page }) => {
  await register(page, 'Giang')
  const second = await page.context().newPage()
  await second.goto('/profile')
  await expect(second.getByLabel('Giới thiệu')).toBeVisible()

  await page.getByLabel('Giới thiệu').fill('từ tab một')
  await page.getByRole('button', { name: 'Lưu hồ sơ' }).click()
  await expect(page.getByText('Đã lưu hồ sơ.')).toBeVisible()

  await second.getByLabel('Giới thiệu').fill('từ tab hai')
  await second.getByRole('button', { name: 'Lưu hồ sơ' }).click()
  await expect(second.getByRole('alert')).toContainText('sửa ở nơi khác')
  await second.setViewportSize({ width: 1280, height: 600 })
  const over = await second.evaluate(
    () => document.documentElement.scrollHeight - document.documentElement.clientHeight,
  )
  expect(over, 'cuộn dọc khi có thông báo').toBeLessThanOrEqual(0)

  await second.getByRole('button', { name: 'Tải bản mới' }).click()
  await expect(second.getByLabel('Giới thiệu')).toHaveValue('từ tab một')
})

test('TC-005 tìm người bằng bàn phím rồi mở hồ sơ', async ({ page, browser }) => {
  const mark = Date.now().toString(36)
  await register(page, `Ánh${mark}`)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Hoa')

  await other.getByRole('searchbox').focus()
  await other.keyboard.type(`anh${mark}`)
  const results = other.getByRole('list', { name: 'Kết quả' }).getByRole('link')
  await expect(results).toHaveCount(1)
  await expect(other.getByRole('searchbox')).toBeFocused()
  await other.screenshot({ path: 'test-results/tim-nguoi.png' })
  await results.focus()
  await other.keyboard.press('Enter')
  await expect(other.getByRole('heading', { name: `Ánh${mark} Nguyen` })).toBeVisible()
  await other.screenshot({ path: 'test-results/ho-so-cong-khai.png' })
  await other.goBack()
  await expect(other.getByRole('searchbox')).toHaveValue(`anh${mark}`)
})

test('TC-007 mời, chấp nhận rồi huỷ kết bạn giữa hai người', async ({ page, browser }) => {
  await register(page, 'Khoa')
  const khoa = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  await page.getByLabel('Ai xem được hồ sơ').selectOption('FRIENDS')
  await expect(page.getByText('Đã đổi.')).toBeVisible()
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Linh')

  await other.goto(`/u/${khoa}`)
  await expect(other.getByText(/giới hạn ai xem/)).toBeVisible()
  await other.getByRole('button', { name: 'Kết bạn' }).focus()
  await other.keyboard.press('Enter')
  await expect(other.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()

  await page.getByRole('link', { name: 'Bạn bè' }).click()
  await expect(page.getByText('Lời mời kết bạn (1)')).toBeVisible()
  await page.screenshot({ path: 'test-results/loi-moi.png' })
  await page.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(page.getByRole('button', { name: 'Bạn bè' })).toBeVisible()
  await page.setViewportSize({ width: 390, height: 844 })
  await page.screenshot({ path: 'test-results/loi-moi-390.png' })

  await other.reload()
  await expect(other.getByRole('heading', { name: 'Gu du lịch' })).toBeVisible()
  await other.screenshot({ path: 'test-results/ho-so-ban-be.png' })
  await expect(other.getByText(/giới hạn ai xem/)).toHaveCount(0)
  await expect(other.getByText('1 người bạn').first()).toBeVisible()
  await other.getByRole('link', { name: 'Người theo dõi' }).click()
  await expect(other.getByRole('heading', { name: 'Người theo dõi (1)' })).toBeVisible()
  await other.getByRole('link', { name: 'Giới thiệu' }).click()
  await other.getByRole('button', { name: 'Bạn bè' }).click()
  await other.getByRole('button', { name: 'Huỷ kết bạn' }).click()
  await expect(other.getByRole('button', { name: 'Kết bạn' })).toBeVisible()
  await expect(other.getByText(/giới hạn ai xem/)).toBeVisible()
})

test('TC-010 theo dõi một chiều, chủ hồ sơ đóng lại thì mất người theo dõi', async ({
  page,
  browser,
}) => {
  await register(page, 'Minh')
  const minh = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Nga')

  await other.goto(`/u/${minh}`)
  await other.getByRole('button', { name: 'Theo dõi' }).focus()
  await other.keyboard.press('Enter')
  await expect(other.getByRole('button', { name: 'Đang theo dõi' })).toBeVisible()
  await other.goto('/friends/following')
  await expect(other.getByRole('link', { name: /Minh Nguyen/ })).toBeVisible()

  await page.getByLabel('Ai xem được hồ sơ').selectOption('FRIENDS')
  await expect(page.getByText('Đã đổi.')).toBeVisible()
  await other.reload()
  await expect(other.getByText('Bạn chưa theo dõi ai')).toBeVisible()
})

test('TC-014 chặn thì không tìm thấy nhau, bỏ chặn thì thấy lại', async ({ page, browser }) => {
  await register(page, 'Phong')
  const phong = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Quyen')
  const quyen = (await other.getByText(/^@user_/).textContent())!.trim().slice(1)

  await page.goto(`/u/${quyen}`)
  await page.getByRole('button', { name: 'Tuỳ chọn khác' }).focus()
  await page.keyboard.press('Enter')
  await page.getByRole('button', { name: 'Chặn' }).press('Enter')
  await expect(page.getByText('Chặn Quyen Nguyen?')).toBeVisible()
  await page.screenshot({ path: 'test-results/chan.png' })
  await page.setViewportSize({ width: 390, height: 844 })
  await page.screenshot({ path: 'test-results/chan-390.png' })
  await page.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Đã chặn (1)' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Đã chặn' })).toBeInViewport({ ratio: 1 })
  await page.screenshot({ path: 'test-results/da-chan-390.png' })

  await other.goto(`/u/${phong}`)
  await expect(other.getByRole('alert')).toContainText('Không tìm thấy')
  await other.goto(`/people?q=${phong}`)
  await expect(other.getByText('Không tìm thấy ai')).toBeVisible()

  await page.getByRole('button', { name: 'Bỏ chặn' }).click()
  await expect(page.getByText('Bạn chưa chặn ai')).toBeVisible()
  await other.goto(`/u/${phong}`)
  await expect(other.getByRole('button', { name: 'Kết bạn' })).toBeVisible()
})
