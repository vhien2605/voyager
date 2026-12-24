import { expect, test, type APIRequestContext, type Browser, type Page } from '@playwright/test'
import { expectAvatarFiles } from './avatar'

const PASSWORD = 'matkhau8'
const newEmail = () => `e2e-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`

const submit = (page: Page) =>
  page
    .locator(
      'button[type=submit]:not([name=cancel-aia]), input[type=submit]:not([name=cancel-aia])',
    )
    .click()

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

const NEW_PASSWORD = 'matkhau-moi-9'

async function choosePassword(page: Page, password: string) {
  await page.locator('#password-new').fill(password)
  await page.locator('#password-confirm').fill(password)
  await submit(page)
}

/** Liên kết trong thư mới nhất gửi tới địa chỉ này (Mailpit). */
async function mailedLink(request: APIRequestContext, email: string) {
  const inbox = 'http://localhost:8025/api/v1'
  let id = ''
  await expect
    .poll(async () => {
      const found = await (await request.get(`${inbox}/search?query=to:${email}`)).json()
      id = found.messages?.[0]?.ID ?? ''
      return id
    })
    .not.toBe('')
  const message = await (await request.get(`${inbox}/message/${id}`)).json()
  return (message.Text as string).match(/http:\/\/localhost:8180\/\S*action-token\S*/)![0]
}

/** Mở thêm một phiên đăng nhập của cùng tài khoản. */
async function secondSession(browser: Browser, request: APIRequestContext, email: string) {
  const page = await (await browser.newContext()).newPage()
  await page.goto('/profile')
  await signIn(page, email, PASSWORD)
  await expect(page.getByText(email)).toBeVisible()
  const tokens = await storedTokens(page)
  const apiStatus = () =>
    request
      .get('/api/users/me', { headers: { Authorization: `Bearer ${tokens.access_token}` } })
      .then((response) => response.status())
  const refreshStatus = () =>
    request
      .post('http://localhost:8180/realms/voyager/protocol/openid-connect/token', {
        form: {
          grant_type: 'refresh_token',
          client_id: 'voyager-ui',
          refresh_token: tokens.refresh_token,
        },
      })
      .then((response) => response.status())
  return { page, apiStatus, refreshStatus }
}

/** Tab của phiên bị huỷ, đang ở trang cần đăng nhập, phải tự về form đăng nhập: máy chủ đóng
 *  WebSocket 4401 trong 3 giây, còn khi socket đang đứt thì lần nối lại (cách nhau tối đa 30 giây,
 *  realtimeService) nhận 401. Không reload hay bấm gì, để tab kẹt ở "đã đăng nhập" thì test đỏ. */
async function expectSignedOut(page: Page) {
  await expect(page.locator('#username')).toBeVisible({ timeout: 45_000 })
  await expect(page).toHaveURL(/localhost:8180/)
}

async function askForReset(page: Page, email: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.getByRole('link', { name: 'Quên mật khẩu?' }).click()
  await page.locator('#username').fill(email)
  await submit(page)
  await expect(page.locator('#username')).toBeVisible()
  return page.locator('.pf-v5-c-alert').innerText()
}

test('TC-006 đổi mật khẩu chặn phiên khác trong vòng 2 phút', async ({
  page,
  browser,
  request,
}) => {
  test.setTimeout(180_000)
  const email = newEmail()
  await fillRegistration(page, email)
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
  const other = await secondSession(browser, request, email)
  expect(await other.apiStatus()).toBe(200)

  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('button', { name: 'Đổi mật khẩu' }).click()
  // FR-003: vừa đăng nhập xong vẫn phải nhập mật khẩu hiện tại.
  await expect(page.locator('#password')).toBeVisible()
  await expect(page.locator('#password-new')).toHaveCount(0)
  await page.locator('#password').fill('sai-mat-khau')
  await submit(page)
  await expect(page.locator('#password-new')).toHaveCount(0)
  await page.locator('#password').fill(PASSWORD)
  await submit(page)
  await choosePassword(page, NEW_PASSWORD)
  await expect(page.getByText(email)).toBeVisible()

  await expect.poll(other.apiStatus, { timeout: 120_000 }).toBe(401)
  expect(await other.refreshStatus()).toBe(400)

  await expectSignedOut(other.page)
})

test('TC-006 đặt lại mật khẩu qua thư, liên kết dùng một lần, không lộ email', async ({
  page,
  browser,
  request,
}) => {
  test.setTimeout(180_000)
  const email = newEmail()
  await fillRegistration(page, email)
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
  const other = await secondSession(browser, request, email)
  await signOut(page)
  expect(await other.apiStatus()).toBe(200)

  const forExisting = await askForReset(page, email)
  const forUnknown = await askForReset(await (await browser.newContext()).newPage(), newEmail())
  expect(forUnknown).toBe(forExisting)

  const link = await mailedLink(request, email)
  const fromMail = await (await browser.newContext()).newPage()
  await fromMail.goto(link)
  await choosePassword(fromMail, NEW_PASSWORD)
  await expect(fromMail.locator('#password-new')).toHaveCount(0)

  await expect.poll(other.apiStatus, { timeout: 120_000 }).toBe(401)
  expect(await other.refreshStatus()).toBe(400)

  const again = await (await browser.newContext()).newPage()
  await again.goto(link)
  await expect(again.locator('#password-new')).toHaveCount(0)

  const login = await (await browser.newContext()).newPage()
  await login.goto('/profile')
  await signIn(login, email, NEW_PASSWORD)
  await expect(login.getByText(email)).toBeVisible()
})

test('FR-002 không cấu hình client Google thì không có nút', async ({ page }) => {
  test.skip(!!process.env.GOOGLE_CLIENT_ID, 'Máy này có client Google')
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()

  await expect(page.locator('#username')).toBeVisible()
  await expect(page.locator('#social-google')).toHaveCount(0)
})

test('FR-002 nút Google chuyển sang Google với redirect URI được chấp nhận', async ({ page }) => {
  test.skip(!process.env.GOOGLE_CLIENT_ID, 'Cần GOOGLE_CLIENT_ID trong infra/.env')
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()

  await page.locator('#social-google').click()

  await expect(page).toHaveURL(/accounts\.google\.com/)
  await expect(page.locator('body')).not.toContainText(/redirect_uri_mismatch|invalid_client/)
  await page.screenshot({ path: 'test-results/google.png' })
})

test('TC-009 sửa hồ sơ, tải lại vẫn còn', async ({ page }) => {
  await fillRegistration(page, newEmail())
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByLabel('Giới thiệu').fill('Thích biển và cà phê')
  await page.getByLabel('Đơn vị tiền tệ').selectOption('USD')
  await page.getByRole('button', { name: 'Lưu hồ sơ' }).click()
  await expect(page.getByRole('status')).toHaveText('Đã lưu hồ sơ.')

  await page.reload()

  await expect(page.getByLabel('Giới thiệu')).toHaveValue('Thích biển và cà phê')
  await expect(page.getByLabel('Đơn vị tiền tệ')).toHaveValue('USD')
})

test('TC-010 lưu sở thích và ngân sách, tải lại vẫn còn', async ({ page }) => {
  await fillRegistration(page, newEmail())
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('link', { name: 'Sở thích và ngân sách' }).click()
  await page.getByLabel('Thiên nhiên').check()
  await page.getByLabel('Cà phê').check()
  await page.getByLabel('Ngân sách mỗi chuyến').fill('20000000')
  await page.getByRole('button', { name: 'Lưu sở thích' }).click()
  await expect(page.getByRole('status')).toHaveText('Đã lưu sở thích.')

  await page.reload()

  await expect(page.getByLabel('Thiên nhiên')).toBeChecked()
  await expect(page.getByLabel('Cà phê')).toBeChecked()
  await expect(page.getByLabel('Ngân sách mỗi chuyến')).toHaveValue('20000000')
})

test('đăng ký không phải cuộn và không xê dịch khi đổi ngôn ngữ', async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 650 })
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  const layout = async () => {
    await page.locator('#kc-page-title').waitFor()
    await page.evaluate(() => document.fonts.ready)
    return {
      card: (await page.locator('.pf-v5-c-login__main').boundingBox())?.y,
      picker: await page.locator('select').boundingBox(),
      overflow: await page.evaluate(() => document.documentElement.scrollHeight - innerHeight),
    }
  }
  const vietnamese = await layout()
  expect(vietnamese.overflow).toBeLessThanOrEqual(0)

  const english = await page.locator('select option', { hasText: 'English' }).getAttribute('value')
  await page.goto(new URL(english!, page.url()).href)
  await expect(page.locator('html')).toHaveAttribute('lang', 'en')

  expect(await layout()).toEqual(vietnamese)
})

/** Token của bên gọi AI (client credentials). */
async function aiToken(request: APIRequestContext) {
  const response = await request.post(
    'http://localhost:8180/realms/voyager/protocol/openid-connect/token',
    {
      form: {
        grant_type: 'client_credentials',
        client_id: 'ai-test',
        client_secret: process.env.KEYCLOAK_AI_TEST_CLIENT_SECRET!,
      },
    },
  )
  return (await response.json()).access_token as string
}

test('TC-011 AI chỉ đọc được nhóm đang bật', async ({ page, request }) => {
  const email = newEmail()
  await fillRegistration(page, email)
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await expect(page.getByText(email)).toBeVisible()
  const user = await storedTokens(page)
  const userId = JSON.parse(Buffer.from(user.access_token.split('.')[1], 'base64url').toString())
    .sub as string
  const read = async (token: string) =>
    request.get(`/api/ai/users/${userId}/profile`, {
      headers: { Authorization: `Bearer ${token}` },
    })
  const token = await aiToken(request)

  const granted = await (await read(token)).json()
  expect(Object.keys(granted).sort()).toEqual(
    ['activity', 'budget', 'interests', 'profile', 'userId'].sort(),
  )
  expect(JSON.stringify(granted)).not.toContain(email)
  expect((await read(user.access_token)).status()).toBe(403)

  await page.getByRole('link', { name: 'Quyền dữ liệu cho AI' }).click()
  await page.getByRole('checkbox', { name: /Ngân sách/ }).click()
  await expect(page.getByRole('checkbox', { name: /Ngân sách/ })).not.toBeChecked()

  await expect.poll(async () => (await (await read(token)).json()).budget).toBeUndefined()
})

test('TC-013 đổi ảnh đại diện qua RustFS và media-worker', async ({ page }) => {
  await fillRegistration(page, newEmail())
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  const input = page.getByLabel('Đổi ảnh đại diện')
  const picture = page.getByRole('img', { name: 'Ảnh đại diện' })
  const fixtures = '../media-worker/src/test/resources/images/'

  await input.setInputFiles(fixtures + 'rotated.webp')
  await expect(picture).toBeVisible({ timeout: 30_000 })
  const first = (await picture.getAttribute('src'))!
  // Ảnh công khai tải được, file nhỏ đúng 128 px và file lớn đúng 512 px.
  await expectAvatarFiles(picture)

  await input.setInputFiles({
    name: 'gia.jpg',
    mimeType: 'image/jpeg',
    buffer: Buffer.from('%PDF-1.7 khong phai anh'),
  })
  await expect(page.getByRole('alert')).toContainText('không dùng được', { timeout: 30_000 })
  await expect(picture).toHaveAttribute('src', first)

  await input.setInputFiles(fixtures + 'rotated.png')
  await expect.poll(() => picture.getAttribute('src'), { timeout: 30_000 }).not.toBe(first)
  // Ảnh cũ bị xoá khỏi kho.
  await expect.poll(async () => (await page.request.get(first)).status()).toBe(404)
  await page.reload()
  await expect(picture).toBeVisible()
  await page.screenshot({ path: 'test-results/ho-so-anh.png' })
})

test('TC-017 lịch sử gồm đăng nhập từ Keycloak và thay đổi hồ sơ', async ({ page }) => {
  // Sự kiện Keycloak được đọc theo chu kỳ, phải hiện trong 2 phút.
  test.setTimeout(180_000)
  await fillRegistration(page, newEmail())
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('textbox', { name: 'Nơi ở' }).fill('Đà Nẵng')
  await page.getByRole('button', { name: 'Lưu hồ sơ' }).click()
  await expect(page.getByText('Đã lưu hồ sơ.')).toBeVisible()
  const address = await page.locator('p', { hasText: '@example.test' }).textContent()
  await signOut(page)
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await signIn(page, address!, PASSWORD)
  await page.getByRole('link', { name: 'An Nguyen' }).click()
  await page.getByRole('link', { name: 'Lịch sử' }).click()

  const history = page.getByRole('listitem')
  await expect(history.filter({ hasText: 'Sửa hồ sơ' })).toHaveCount(1)
  await expect(async () => {
    await page.reload()
    await expect(history.filter({ hasText: 'Đăng xuất' })).toHaveCount(1, { timeout: 2_000 })
    await expect(history.filter({ hasText: 'Đăng nhập' })).not.toHaveCount(0, { timeout: 2_000 })
  }).toPass({ timeout: 120_000, intervals: [5_000] })
  await page.screenshot({ path: 'test-results/lich-su.png' })
})

async function signInAs(browser: Browser, email: string, password: string) {
  const page = await (await browser.newContext()).newPage()
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await signIn(page, email, password)
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
  return page
}

test('TC-019 admin cấp quyền, khoá và mở khoá trên Keycloak thật', async ({ browser }) => {
  test.skip(!process.env.SEED_PASSWORD, 'đặt SEED_PASSWORD như trong infra/.env')
  const email = newEmail()
  const target = await (await browser.newContext()).newPage()
  // Gắn trước khi trang mở kết nối realtime, để không lỡ lần đóng hay mở nào.
  const sockets = new Set<object>()
  target.on('websocket', (socket) => {
    if (!new URL(socket.url()).pathname.startsWith('/ws')) return
    sockets.add(socket)
    socket.on('close', () => sockets.delete(socket))
  })
  await fillRegistration(target, email)
  await target.getByRole('link', { name: 'An Nguyen' }).click()
  await expect(target.getByText(email)).toBeVisible()

  const admin = await signInAs(browser, 'superadmin@voyager.test', process.env.SEED_PASSWORD!)
  await admin.getByRole('link', { name: 'Quản trị', exact: true }).click()
  await admin.getByRole('main').getByRole('searchbox').fill(email)
  await admin.getByRole('button', { name: 'Tìm' }).click()
  const row = admin.getByRole('listitem')
  await expect(row).toHaveCount(1)
  await expect(row).toContainText(email)

  await expect.poll(() => sockets.size).toBeGreaterThan(0)
  await row.getByRole('button', { name: 'Cấp Moderator' }).click()
  await expect(row.getByRole('button', { name: 'Thu hồi Moderator' })).toBeVisible()
  const beforeRevoke = [...sockets]
  await row.getByRole('button', { name: 'Thu hồi Moderator' }).click()
  await expect(row.getByRole('button', { name: 'Cấp Moderator' })).toBeVisible()
  // Đổi vai trò đóng kết nối (4401) rồi tab tự đổi token và nối lại; khoá giữa chừng thì tab có thể
  // đăng nhập lại qua SSO còn sống và nhận trang lỗi. Đợi kết nối mới rồi mới khoá.
  await expect
    .poll(() => sockets.size > 0 && beforeRevoke.every((old) => !sockets.has(old)), {
      timeout: 45_000,
    })
    .toBe(true)

  await row.getByRole('button', { name: 'Khoá' }).click()
  await expect(row).toContainText('Đã khoá')
  await admin.screenshot({ path: 'test-results/quan-tri.png' })
  await expectSignedOut(target)
  await signIn(target, email, PASSWORD)
  await expect(target.locator('#username')).toBeVisible()

  await row.getByRole('button', { name: 'Mở khoá' }).click()
  await expect(row).not.toContainText('Đã khoá')
  await target.locator('#password').fill(PASSWORD)
  await submit(target)
  await expect(target.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
})

test('TC-018 người không phải admin không có mục quản trị và bị API từ chối', async ({ page }) => {
  await fillRegistration(page, newEmail())
  await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Quản trị', exact: true })).toHaveCount(0)

  await page.goto('/admin/users')

  await expect(page.getByRole('alert')).toContainText('không đủ quyền')
})
