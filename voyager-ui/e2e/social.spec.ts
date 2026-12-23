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
