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
  return email
}

async function login(page: Page, email: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.locator('#username').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.locator('[type=submit]').click()
  await expect(page.getByRole('button', { name: /^Thông báo/ })).toBeVisible()
}

/** Kết nối realtime đang mở của một tab. */
function realtimeSockets(page: Page) {
  const open = new Set<object>()
  page.on('websocket', (socket) => {
    if (!new URL(socket.url()).pathname.startsWith('/ws')) return
    open.add(socket)
    socket.on('close', () => open.delete(socket))
  })
  return open
}

async function invite(page: Page, username: string) {
  await page.goto(`/u/${username}`)
  await page.getByRole('button', { name: 'Kết bạn' }).click()
  await expect(page.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()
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
  await other.getByRole('button', { name: 'Bạn bè' }).focus()
  await other.keyboard.press('Enter')
  // Tiêu điểm vào nút an toàn; nút huỷ đứng ngay trước nó.
  await expect(other.getByRole('button', { name: 'Giữ lại' })).toBeFocused()
  await other.keyboard.press('Shift+Tab')
  await expect(other.getByRole('button', { name: 'Huỷ kết bạn' })).toBeFocused()
  await other.keyboard.press('Enter')
  await expect(other.getByRole('button', { name: 'Kết bạn' })).toBeFocused()
  await expect(other.getByText(/giới hạn ai xem/)).toBeVisible()
})

test('TC-007 từ chối bằng bàn phím rồi người kia mời lại được', async ({ page, browser }) => {
  await register(page, 'Hung')
  const hung = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Kim')
  await invite(other, hung)

  await page.goto('/friends')
  await page.getByRole('button', { name: 'Từ chối Kim Nguyen' }).focus()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('button', { name: 'Kết bạn Kim Nguyen' })).toBeFocused()

  // Người gửi không được báo là bị từ chối, chỉ thấy lại nút mời.
  await other.reload()
  await other.getByRole('button', { name: 'Kết bạn' }).click()
  await expect(other.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('button', { name: 'Chấp nhận Kim Nguyen' })).toBeVisible()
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

  await page.getByRole('button', { name: 'Bỏ chặn Quyen Nguyen' }).focus()
  await page.keyboard.press('Enter')
  await expect(page.getByText('Bạn chưa chặn ai')).toBeVisible()
  await other.goto(`/u/${phong}`)
  await expect(other.getByRole('button', { name: 'Kết bạn' })).toBeVisible()
})

test('TC-014 hai người bạn chặn nhau cả hai chiều thì không ai thấy tên ai', async ({
  page,
  browser,
}) => {
  await register(page, 'Lam')
  const lam = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'My')
  const my = (await other.getByText(/^@user_/).textContent())!.trim().slice(1)
  await invite(page, my)
  await other.goto('/friends')
  await other.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(other.getByRole('button', { name: 'Bạn bè' })).toBeVisible()

  const block = async (tab: Page) => {
    await tab.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
    await tab.getByRole('button', { name: 'Chặn' }).click()
    await tab.getByRole('button', { name: 'Chặn', exact: true }).click()
    await expect(tab.getByRole('heading', { name: 'Đã chặn (1)' })).toBeVisible()
  }
  // Mở hồ sơ trước khi bị chặn: sau đó hồ sơ trả 404, không còn nút để chặn lại.
  await other.goto(`/u/${lam}`)
  await expect(other.getByRole('button', { name: 'Tuỳ chọn khác' })).toBeVisible()
  await page.goto(`/u/${my}`)
  await block(page)
  await block(other)

  const hidden = 'Người dùng không hiển thị'
  await expect(other.getByRole('listitem').filter({ hasText: hidden })).toHaveCount(1)
  await expect(other.getByText('Lam Nguyen', { exact: true })).toHaveCount(0)
  await page.reload()
  await expect(page.getByRole('listitem').filter({ hasText: hidden })).toHaveCount(1)
  await expect(page.getByText('My Nguyen', { exact: true })).toHaveCount(0)

  await page.getByRole('button', { name: `Bỏ chặn ${hidden}` }).focus()
  await page.keyboard.press('Enter')
  await expect(page.getByText('Bạn chưa chặn ai')).toBeVisible()
  await other.reload()
  await other.getByRole('button', { name: 'Bỏ chặn Lam Nguyen' }).click()
  await expect(other.getByText('Bạn chưa chặn ai')).toBeVisible()
  // Bỏ chặn không khôi phục bạn bè.
  await other.goto(`/u/${lam}`)
  await expect(other.getByRole('button', { name: 'Kết bạn' })).toBeVisible()
})

test('TC-017 chuông báo lời mời và người theo dõi, đọc ở tab này thì tab kia đổi số', async ({
  page,
  browser,
}) => {
  await register(page, 'Rin')
  const rin = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Son')
  await other.goto(`/u/${rin}`)
  await other.getByRole('button', { name: 'Theo dõi' }).click()
  await expect(other.getByRole('button', { name: 'Đang theo dõi' })).toBeVisible()
  await other.getByRole('button', { name: 'Kết bạn' }).click()
  await expect(other.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()

  const second = await page.context().newPage()
  const secondSockets = realtimeSockets(second)
  await second.goto('/friends')
  await expect.poll(() => secondSockets.size).toBe(1)
  const secondBell = second.getByRole('button', { name: /^Thông báo/ })
  await expect(async () => {
    await page.reload()
    await expect(page.getByRole('button', { name: 'Thông báo, 2 chưa đọc' })).toBeVisible()
  }).toPass({ timeout: 10_000 })
  await expect(page.getByRole('link', { name: 'Bạn bè, 1 lời mời đang chờ' })).toBeVisible()

  await page.getByRole('button', { name: /^Thông báo/ }).focus()
  await page.keyboard.press('Enter')
  const rows = page.getByRole('list', { name: 'Danh sách thông báo' }).getByRole('listitem')
  await expect(rows).toHaveCount(2)
  await expect(rows.first()).toContainText('Son Nguyen đã gửi cho bạn lời mời kết bạn.')
  await expect(rows.last()).toContainText('Son Nguyen đã bắt đầu theo dõi bạn.')
  await page.screenshot({ path: 'test-results/chuong.png' })

  // Cả hai tab đã có số hiện tại trước khi đọc, nên số đổi sau đó là do máy chủ đẩy.
  await expect(secondBell).toHaveAccessibleName('Thông báo, 2 chưa đọc')
  await rows.first().getByRole('link').press('Enter')
  await expect(page.getByText('Lời mời kết bạn (1)')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Thông báo, 1 chưa đọc' })).toBeVisible()
  await expect(secondBell).toHaveAccessibleName('Thông báo, 1 chưa đọc')

  await page.setViewportSize({ width: 390, height: 844 })
  await page.getByRole('link', { name: 'Thông báo, 1 chưa đọc' }).click()
  await page.screenshot({ path: 'test-results/chuong-390.png' })
  await page.getByRole('button', { name: 'Đọc tất cả' }).focus()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('link', { name: 'Thông báo', exact: true })).toBeVisible()
  await expect(page.getByRole('img', { name: 'Chưa đọc' })).toHaveCount(0)
})

test('TC-021 hai tab cùng đổi số ngay, mất mạng rồi có lại thì đủ và không trùng', async ({
  page,
  browser,
}) => {
  await register(page, 'Tam')
  const tam = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  const second = await page.context().newPage()
  await second.goto('/friends')
  await expect(second.getByRole('button', { name: 'Thông báo', exact: true })).toBeVisible()
  const other = await (await browser.newContext()).newPage()
  await register(other, 'Uyen')
  const third = await (await browser.newContext()).newPage()
  await register(third, 'Vinh')
  const bell = (tab: Page) => tab.getByRole('button', { name: /^Thông báo/ })

  // Không tải lại, không focus: số đổi là do máy chủ đẩy.
  await other.goto(`/u/${tam}`)
  await other.getByRole('button', { name: 'Theo dõi' }).click()
  for (const tab of [page, second]) {
    await expect(bell(tab)).toHaveAccessibleName('Thông báo, 1 chưa đọc')
  }
  const notice = page.getByRole('status').filter({ hasText: 'Uyen Nguyen' })
  await expect(notice).toContainText('đã bắt đầu theo dõi bạn.')
  await page.setViewportSize({ width: 390, height: 844 })
  const over = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)
  expect(over, 'cuộn ngang khi có thông báo ngắn').toBeLessThanOrEqual(0)
  await page.screenshot({ path: 'test-results/thong-bao-ngan-390.png' })
  await page.setViewportSize({ width: 1280, height: 720 })
  await expect(notice).toHaveCount(0, { timeout: 10_000 })

  await page.context().setOffline(true)
  await invite(other, tam)
  await invite(third, tam)
  await expect(bell(page)).toHaveAccessibleName('Thông báo, 1 chưa đọc')
  await page.context().setOffline(false)

  // Lần nối lại đầu chờ tới 10 giây.
  for (const tab of [page, second]) {
    await expect(bell(tab)).toHaveAccessibleName('Thông báo, 3 chưa đọc', { timeout: 15_000 })
    await expect(tab.getByRole('link', { name: 'Bạn bè, 2 lời mời đang chờ' })).toBeVisible()
    await bell(tab).click()
    const rows = tab.getByRole('list', { name: 'Danh sách thông báo' }).getByRole('listitem')
    await expect(rows).toHaveCount(3)
    await expect(rows.filter({ hasText: 'Uyen Nguyen đã gửi' })).toHaveCount(1)
    await expect(rows.filter({ hasText: 'Vinh Nguyen đã gửi' })).toHaveCount(1)
  }
})

test('TC-020 đăng xuất thì kết nối của phiên đó bị cắt, phiên khác vẫn nhận', async ({
  page,
  browser,
}) => {
  const email = await register(page, 'Xuan')
  const xuan = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  // Tab thứ hai dùng chung phiên Keycloak với tab sẽ đăng xuất.
  const sameSession = await page.context().newPage()
  const sameSockets = realtimeSockets(sameSession)
  await sameSession.goto('/friends')
  // Về trang công khai, để khi hết phiên tab đứng yên thay vì chuyển sang Keycloak.
  await sameSession.getByRole('link', { name: 'Voyager' }).click()
  await expect.poll(() => sameSockets.size).toBe(1)
  const elsewhere = await (await browser.newContext()).newPage()
  const elsewhereSockets = realtimeSockets(elsewhere)
  await login(elsewhere, email)
  await expect.poll(() => elsewhereSockets.size).toBe(1)

  await page.getByRole('button', { name: 'Đăng xuất' }).click()

  // Máy chủ đóng 4401 trong 5 giây; tab không đổi được token nên tự thoát.
  await expect(sameSession.getByRole('button', { name: 'Đăng nhập' })).toBeVisible({
    timeout: 10_000,
  })
  await expect.poll(() => sameSockets.size).toBe(0)

  const other = await (await browser.newContext()).newPage()
  await register(other, 'Yen')
  await other.goto(`/u/${xuan}`)
  await other.getByRole('button', { name: 'Theo dõi' }).click()
  await expect(elsewhere.getByRole('button', { name: 'Thông báo, 1 chưa đọc' })).toBeVisible()
  expect(elsewhereSockets.size).toBe(1)
  expect(sameSockets.size).toBe(0)
})

test('TC-028 bạn bè thấy nhau online, người lạ thì không, tắt hoặc huỷ kết bạn là hết', async ({
  page,
  browser,
}) => {
  test.setTimeout(210_000)
  const username = async (tab: Page) =>
    (await tab.getByText(/^@user_/).textContent())!.trim().slice(1)
  await register(page, 'Bao')
  const bao = await username(page)
  const friend = await (await browser.newContext()).newPage()
  await register(friend, 'Cuc')
  const cuc = await username(friend)
  const stranger = await (await browser.newContext()).newPage()
  await register(stranger, 'Dao')

  await invite(page, cuc)
  await friend.goto('/friends')
  await friend.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(friend.getByRole('button', { name: 'Bạn bè' })).toBeVisible()

  const dot = (tab: Page) => tab.getByRole('img', { name: 'Đang online' })
  await page.goto('/friends/all')
  await friend.goto(`/u/${bao}`)
  // Máy chủ báo "không biết" trong 30 giây đầu sau khi khởi động.
  await expect(async () => {
    await page.reload()
    await expect(dot(page)).toHaveCount(1, { timeout: 3_000 })
  }).toPass({ timeout: 45_000 })
  await expect(dot(friend).first()).toBeVisible()
  await page.screenshot({ path: 'test-results/online-ban-be.png' })

  await stranger.goto(`/u/${cuc}`)
  await expect(stranger.getByRole('heading', { name: 'Cuc Nguyen' })).toBeVisible()
  // Chờ kết nối của người lạ nhận xong ảnh chụp đầu tiên rồi mới khẳng định là không có chấm.
  await stranger.waitForTimeout(2_000)
  await expect(dot(stranger)).toHaveCount(0)

  // Tắt trạng thái thì cả hai phía đều hết thấy; bật lại thì thấy lại.
  const toggle = page.getByRole('switch', { name: 'Hiện khi tôi đang online' })
  await expect(toggle).toBeChecked()
  await toggle.focus()
  await page.keyboard.press('Space')
  await expect(toggle).not.toBeChecked()
  await expect(dot(page)).toHaveCount(0, { timeout: 5_000 })
  await expect(dot(friend)).toHaveCount(0, { timeout: 5_000 })
  await page.keyboard.press('Space')
  await expect(toggle).toBeChecked()
  await expect(dot(page)).toHaveCount(1, { timeout: 5_000 })
  await expect(dot(friend).first()).toBeVisible()

  // Một bên tải lại trang: bên kia không thấy chấm tắt lúc nào.
  await friend.evaluate(() => {
    new MutationObserver(() => {
      if (!document.querySelector('[aria-label="Đang online"]')) document.body.dataset.gone = 'yes'
    }).observe(document.body, { subtree: true, childList: true })
  })
  await page.reload()
  await expect(dot(page)).toHaveCount(1)
  await friend.waitForTimeout(3_000)
  await expect(friend.locator('body')).not.toHaveAttribute('data-gone', 'yes')

  await friend.getByRole('button', { name: 'Bạn bè' }).click()
  await friend.getByRole('button', { name: 'Huỷ kết bạn' }).click()
  // Trang của page không tải lại danh sách: chấm mất là do máy chủ đẩy.
  await Promise.all(
    [page, friend].map((tab) => expect(dot(tab)).toHaveCount(0, { timeout: 5_000 })),
  )

  // Kết bạn lại rồi chặn: chấm cũng mất do máy chủ đẩy.
  await invite(page, cuc)
  await friend.goto('/friends')
  await friend.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(friend.getByRole('button', { name: 'Bạn bè' })).toBeVisible()
  await page.goto('/friends/all')
  await expect(async () => {
    await page.reload()
    await expect(dot(page)).toHaveCount(1, { timeout: 3_000 })
  }).toPass({ timeout: 45_000 })
  await friend.goto(`/u/${bao}`)
  await friend.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
  await friend.getByRole('button', { name: 'Chặn' }).click()
  await friend.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(friend.getByRole('heading', { name: 'Đã chặn (1)' })).toBeVisible()
  await expect(dot(page)).toHaveCount(0, { timeout: 5_000 })
})
