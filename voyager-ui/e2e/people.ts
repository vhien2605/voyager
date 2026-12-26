import { expect, type Page } from '@playwright/test'

const PASSWORD = 'matkhau8'

export async function register(page: Page, name: string) {
  const email = `social-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page.locator('#email').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.locator('#password-confirm').fill(PASSWORD)
  await page.locator('#firstName').fill(name)
  await page.locator('#lastName').fill('Nguyen')
  await page.locator('[type=submit]').click()
  await account(page, `${name} Nguyen`).click()
  await expect(page.getByText(email)).toBeVisible()
  return email
}

/** Liên kết tới hồ sơ của mình trên thanh đầu trang; bảng tin có thể có bài của người trùng tên. */
export const account = (page: Page, name = 'An Nguyen') =>
  page.getByRole('navigation', { name: 'Tài khoản' }).getByRole('link', { name })

export async function login(page: Page, email: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.locator('#username').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.locator('[type=submit]').click()
  await expect(page.getByRole('button', { name: /^Thông báo/ })).toBeVisible()
}

export async function invite(page: Page, username: string) {
  await page.goto(`/u/${username}`)
  await page.getByRole('button', { name: 'Kết bạn' }).click()
  await expect(page.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()
}
