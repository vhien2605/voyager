import { expect, test, type Page } from '@playwright/test'

const PASSWORD = 'matkhau8'
const newEmail = () => `e2e-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`

const submit = (page: Page) => page.locator('button[type=submit], input[type=submit]').click()

async function fillRegistration(page: Page, email: string, password = PASSWORD) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page.locator('#email').fill(email)
  await page.locator('#password').fill(password)
  await page.locator('#password-confirm').fill(password)
  await page.locator('#firstName').fill('An')
  await page.locator('#lastName').fill('Nguyen')
  await submit(page)
}

async function signIn(page: Page, email: string, password: string) {
  await page.locator('#username').fill(email)
  await page.locator('#password').fill(password)
  await submit(page)
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: 'Đăng xuất' }).click()
  await expect(page.getByRole('button', { name: 'Đăng nhập' })).toBeVisible()
}

/** Token mà oidc-client-ts giữ trong tab. */
async function storedTokens(page: Page) {
  return page.evaluate(() => {
    const key = Object.keys(sessionStorage).find((k) => k.startsWith('oidc.user:'))!
    return JSON.parse(sessionStorage.getItem(key)!) as {
      access_token: string
      refresh_token: string
    }
  })
}

test('TC-001 đăng ký, xem hồ sơ, đăng xuất và đăng nhập lại', async ({ page }) => {
  const email = newEmail()
  await fillRegistration(page, email)

  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await expect(page.getByText(email)).toBeVisible()
  await page.screenshot({ path: 'test-results/ho-so.png' })
  await signOut(page)

  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.locator('#username')).toBeVisible()
  await page.screenshot({ path: 'test-results/dang-nhap.png' })
  await signIn(page, email, PASSWORD)
  await expect(page.getByRole('link', { name: 'An Nguyen' })).toBeVisible()
})

test('TC-002 mật khẩu 7 ký tự bị từ chối', async ({ page }) => {
  await fillRegistration(page, newEmail(), 'matkhau')

  await expect(page.locator('#input-error-password')).toBeVisible()
  await expect(page).toHaveURL(/localhost:8180/)
})

test('TC-002 đăng ký trùng email không lộ rằng email đã tồn tại', async ({ page, browser }) => {
  const email = newEmail()
  await fillRegistration(page, email)
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()

  const other = await (await browser.newContext()).newPage()
  await fillRegistration(other, email)

  await expect(other.getByText('Không tạo được tài khoản với thông tin này.')).toBeVisible()
  await expect(other.getByText(/tồn tại|already exists/i)).toHaveCount(0)
})

test('TC-002 sai 5 lần thì đúng mật khẩu vẫn bị chặn', async ({ page }) => {
  const email = newEmail()
  await fillRegistration(page, email)
  await signOut(page)
  await page.getByRole('button', { name: 'Đăng nhập' }).click()

  for (let attempt = 1; attempt <= 5; attempt++) {
    await signIn(page, email, 'sai-mat-khau')
    await expect(page.locator('#input-error-username, #input-error')).toBeVisible()
  }
  await signIn(page, email, PASSWORD)

  await expect(page).toHaveURL(/localhost:8180/)
  await expect(page.locator('#input-error-username, #input-error')).toBeVisible()
})

test('TC-003 đăng xuất làm cả access token và refresh token cũ mất hiệu lực', async ({
  page,
  request,
}) => {
  await fillRegistration(page, newEmail())
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
  const tokens = await storedTokens(page)
  const me = () =>
    request.get('/api/users/me', { headers: { Authorization: `Bearer ${tokens.access_token}` } })
  expect((await me()).status()).toBe(200)

  await signOut(page)

  expect((await me()).status()).toBe(401)
  const refresh = await request.post(
    'http://localhost:8180/realms/voyager/protocol/openid-connect/token',
    {
      form: {
        grant_type: 'refresh_token',
        client_id: 'voyager-ui',
        refresh_token: tokens.refresh_token,
      },
    },
  )
  expect(refresh.status()).toBe(400)
})

for (const email of ['user', 'moderator', 'admin', 'superadmin'].map((n) => `${n}@voyager.test`)) {
  test(`TC-021 tài khoản mẫu ${email} đăng nhập và xem được hồ sơ`, async ({ page }) => {
    const password = process.env.SEED_PASSWORD
    test.skip(!password, 'Cần SEED_PASSWORD từ infra/.env')
    await page.goto('/profile')
    await signIn(page, email, password!)

    await expect(page.getByText(email)).toBeVisible()
  })
}
