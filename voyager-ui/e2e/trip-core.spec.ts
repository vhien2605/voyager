import { expect, test, type Page } from '@playwright/test'
import { api, befriend, newPerson } from './posts'

/**
 * trip-core (M03 + M04). Tên test theo TC của docs/features/trip-core/06-testcases.md. Các bước
 * lịch trình, ba màn, cùng làm và phiên bản thêm dần theo STORY-003…STORY-009.
 */

/** Ngày theo lịch của máy chạy test, dạng `YYYY-MM-DD`, cách hôm nay `days` ngày. */
function dayFromToday(days: number) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
const shown = (iso: string) => iso.split('-').reverse().join('/')
/** Ảnh PNG 1×1 trả thay tile OpenStreetMap (TC-018: e2e không tải tile thật). */
const TILE = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=',
  'base64',
)

/** Lệnh ghi của trip-service cần `If-Match` (ADR-028); `api` của posts.ts không gửi được. */
async function write<T>(
  page: Page,
  method: 'POST' | 'PATCH' | 'PUT',
  path: string,
  revision: number,
  body?: object,
): Promise<T> {
  const answer = await page.evaluate(
    async ({ method, path, revision, body }) => {
      const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
      const token = JSON.parse(sessionStorage.getItem(key)!).access_token
      const response = await fetch(`/api${path}`, {
        method,
        headers: {
          Authorization: `Bearer ${token}`,
          'Content-Type': 'application/json',
          'If-Match': `"${revision}"`,
        },
        body: body && JSON.stringify(body),
      })
      return { status: response.status, data: await response.json() }
    },
    { method, path, revision, body },
  )
  expect(answer.status, `${method} ${path}`).toBeLessThan(300)
  return answer.data as T
}

/**
 * Lỗi của trang trong TC-020: exception JavaScript chưa bắt, và request hỏng của API chuyến đi trừ
 * 412 dự kiến. Lỗi của các service tắt trong stack e2e (thông báo, bảng tin) không tính.
 */
function consoleErrors(page: Page) {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('console', (message) => {
    if (message.type() !== 'error') return
    const url = message.location().url
    if (/\/api\/trip/.test(url) && !message.text().includes('412'))
      errors.push(`${message.text()} ${url}`)
  })
  return errors
}

test.describe('trip-core', () => {
  test('TC-019 lập chuyến đi Hội An 2 ngày, xếp lịch, xem ba màn và xác nhận', async ({
    browser,
  }) => {
    const lan = await newPerson(browser, 'Lan')
    const page = lan.page
    // TC-018 bước 2: tile đi vào page.route; mọi request ra ngoài khác làm test fail.
    let tiles = 0
    const outside: string[] = []
    page.on('request', (request) => {
      const host = new URL(request.url()).hostname
      if (!['localhost', '127.0.0.1', 'tile.openstreetmap.org'].includes(host))
        outside.push(request.url())
    })
    await page.route('https://tile.openstreetmap.org/**', (route) => {
      tiles++
      return route.fulfill({ status: 200, contentType: 'image/png', body: TILE })
    })
    const start = dayFromToday(30)
    const end = dayFromToday(31)

    await page.getByRole('link', { name: 'Chuyến đi' }).click()
    await expect(page.getByText('Chưa có chuyến đi nào')).toBeVisible()
    await page.getByRole('button', { name: 'Tạo chuyến đi' }).first().click()

    const dialog = page.getByRole('dialog', { name: 'Tạo chuyến đi' })
    await dialog.getByLabel('Tên chuyến đi').fill('Hội An 2 ngày')
    await dialog.getByLabel('Ngày bắt đầu').fill(start)
    await dialog.getByLabel('Số ngày').fill('2')
    const picker = dialog.getByLabel('Thêm điểm đến')
    await expect(picker).toBeEnabled()
    await picker.selectOption({ label: 'Hội An' })
    await expect(dialog.getByRole('list', { name: 'Điểm đến đã chọn' })).toContainText('Hội An')
    await dialog.getByRole('button', { name: 'Lưu' }).click()

    await expect(page.getByRole('heading', { name: 'Hội An 2 ngày' })).toBeVisible()
    await expect(page).toHaveURL(/\/trips\/[0-9a-f-]{36}$/)
    await expect(page.getByRole('status', { name: 'Trạng thái' })).toHaveText('Nháp')
    await expect(page.getByText(`${shown(start)} – ${shown(end)} · 2 ngày`)).toBeVisible()
    await expect(page.getByText('Hội An', { exact: true })).toBeVisible()

    // Bước 3: hai Place từ danh mục và một việc tự do vào Ngày 1; giờ do máy chủ gợi ý.
    const day1 = page.getByRole('region', { name: /^Ngày 1/ })
    for (const name of ['Chùa Cầu', 'Phố cổ Hội An']) {
      await day1.getByRole('button', { name: '+ Thêm hoạt động' }).click()
      const add = page.getByRole('dialog', { name: 'Thêm hoạt động' })
      await add.getByLabel('Tìm địa điểm').fill(name)
      await add.getByRole('button', { name: 'Tìm', exact: true }).click()
      await add
        .getByRole('list', { name: 'Kết quả tìm địa điểm' })
        .getByRole('button', { name: new RegExp(`^${name}`) })
        .first()
        .click()
      await add.getByRole('button', { name: 'Thêm' }).click()
      await expect(add).toHaveCount(0)
    }
    await day1.getByRole('button', { name: '+ Thêm hoạt động' }).click()
    const custom = page.getByRole('dialog', { name: 'Thêm hoạt động' })
    await custom.getByLabel('Việc tự do').check()
    await custom.getByLabel('Tên hoạt động').fill('Ăn trưa')
    await custom.getByRole('button', { name: 'Thêm' }).click()
    await expect(custom).toHaveCount(0)

    // Ba thẻ và một đoạn di chuyển Chùa Cầu → Phố cổ từ OSRM giả (15 phút, 5 km); việc tự do không
    // có đoạn.
    const items = day1.getByRole('listitem')
    await expect(items).toHaveCount(4)
    await expect(items.nth(0)).toContainText('Chùa Cầu')
    await expect(items.nth(0)).toContainText(/08:00–\d{2}:\d{2}/)
    await expect(items.nth(1)).toHaveText(/Di chuyển 15 phút · 5 km$/)
    await expect(items.nth(2)).toContainText('Phố cổ Hội An')
    await expect(items.nth(3)).toContainText('Ăn trưa')
    await expect(page.getByText('3 hoạt động · Di chuyển 15 phút · 5 km')).toBeVisible()

    // Bước 4: Lịch và Bản đồ đọc cùng lịch trình.
    const screens = page.getByRole('tablist', { name: 'Màn lịch trình' })
    await screens.getByRole('tab', { name: 'Lịch' }).click()
    await expect(page.getByRole('button', { name: /^Chùa Cầu 08:00–/ })).toBeVisible()
    await screens.getByRole('tab', { name: 'Bản đồ' }).click()
    await expect(page.locator('.leaflet-marker-icon')).toHaveCount(2)
    await expect(page.getByText('© OpenStreetMap contributors')).toBeVisible()
    await expect.poll(() => tiles).toBeGreaterThan(0)
    await screens.getByRole('tab', { name: 'Timeline' }).click()

    // Bước 5: có ngày và hoạt động đã xếp ngày thì xác nhận được.
    const status = page.getByRole('status', { name: 'Trạng thái' })
    await page.getByRole('button', { name: 'Lên kế hoạch' }).click()
    await expect(status).toHaveText('Đang lên kế hoạch')
    await page.getByRole('button', { name: 'Xác nhận' }).click()
    await expect(status).toHaveText('Đã xác nhận')

    await page.getByRole('link', { name: 'Chuyến đi của tôi' }).click()
    const card = page.getByRole('link', { name: /Hội An 2 ngày/ })
    await expect(card).toContainText('Đã xác nhận')
    await expect(card).toContainText('Chủ chuyến đi')
    expect(outside).toEqual([])
  })

  test('TC-003 người ngoài mở link chuyến đi thấy "Không tìm thấy"', async ({ browser }) => {
    const owner = await newPerson(browser, 'Minh')
    const created = await api(owner.page, 'POST', '/trips', { name: 'Riêng tư' })

    const outsider = await newPerson(browser, 'Khoa')
    await outsider.page.goto(`/trips/${created.id}`)

    await expect(
      outsider.page.getByRole('heading', { name: 'Không tìm thấy chuyến đi' }),
    ).toBeVisible()
    await expect(outsider.page.getByText('Riêng tư')).toHaveCount(0)
  })

  test('TC-004/TC-005 (FE) sửa, chuyển trạng thái, huỷ và xoá chuyến đi', async ({ browser }) => {
    const an = await newPerson(browser, 'An')
    const page = an.page
    const created = await api(an.page, 'POST', '/trips', {
      name: 'Đà Nẵng cuối tuần',
      startDate: dayFromToday(40),
      endDate: dayFromToday(41),
    })
    await page.goto(`/trips/${created.id}`)
    await expect(page.getByRole('heading', { name: 'Đà Nẵng cuối tuần' })).toBeVisible()

    await page.getByRole('button', { name: 'Sửa' }).click()
    const dialog = page.getByRole('dialog', { name: 'Sửa chuyến đi' })
    await dialog.getByLabel('Tên chuyến đi').fill('Đà Nẵng 2 ngày')
    const picker = dialog.getByLabel('Thêm điểm đến')
    await expect(picker).toBeEnabled()
    await picker.selectOption({ label: 'Đà Nẵng' })
    await dialog.getByRole('button', { name: 'Lưu' }).click()
    await expect(page.getByRole('heading', { name: 'Đà Nẵng 2 ngày' })).toBeVisible()
    await expect(page.getByText('Đà Nẵng', { exact: true })).toBeVisible()

    const status = page.getByRole('status', { name: 'Trạng thái' })
    await page.getByRole('button', { name: 'Lên kế hoạch' }).click()
    await expect(status).toHaveText('Đang lên kế hoạch')
    // Chưa có hoạt động nào đã xếp ngày (TC-019, kết quả cuối).
    await page.getByRole('button', { name: 'Xác nhận' }).click()
    await expect(page.getByRole('alert')).toContainText('Cần đặt ngày và ít nhất một hoạt động')
    await expect(status).toHaveText('Đang lên kế hoạch')

    await page.getByRole('button', { name: 'Huỷ chuyến đi' }).click()
    const ask = page.getByRole('dialog', { name: 'Huỷ chuyến đi?' })
    await ask.getByRole('button', { name: 'Huỷ chuyến đi' }).click()
    await expect(status).toHaveText('Đã huỷ')
    await expect(page.getByRole('button', { name: 'Sửa' })).toHaveCount(0)

    await page.getByRole('button', { name: 'Xoá' }).click()
    await page
      .getByRole('dialog', { name: 'Xoá chuyến đi?' })
      .getByRole('button', { name: 'Xoá' })
      .click()
    await expect(page).toHaveURL(/\/trips$/)
    await page.getByRole('tab', { name: 'Đã huỷ' }).click()
    await expect(page.getByText('Chưa có chuyến đi nào')).toBeVisible()
  })

  test('TC-020/TC-021 cùng lên kế hoạch: mời, chuyển ngày, phiên bản, xung đột, vai trò, sao chép', async ({
    browser,
  }) => {
    const lan = await newPerson(browser, 'Lan')
    const minh = await newPerson(browser, 'Minh')
    await befriend(lan, minh)
    const a = lan.page
    const b = minh.page
    const errors = [consoleErrors(a), consoleErrors(b)]
    const trip = await api<{ id: string; revision: number }>(a, 'POST', '/trips', {
      name: 'Hội An 2 ngày',
      startDate: dayFromToday(30),
      endDate: dayFromToday(31),
      destinations: [{ kind: 'DESTINATION', code: 'HOI_AN' }],
    })
    let revision = trip.revision
    for (const title of ['Chùa Cầu', 'Phố cổ Hội An', 'Ăn trưa']) {
      const view = await write<{ revision: number }>(
        a,
        'POST',
        `/trips/${trip.id}/itinerary/activities`,
        revision,
        { title, dayIndex: 1 },
      )
      revision = view.revision
    }

    // Bước 1: Lan mời Minh làm người cùng lên kế hoạch; Minh chấp nhận ở trang Chuyến đi.
    await a.goto(`/trips/${trip.id}`)
    await a.getByRole('tab', { name: 'Thành viên' }).click()
    await a.getByRole('button', { name: 'Mời bạn bè' }).click()
    const invite = a.getByRole('dialog', { name: 'Mời bạn bè' })
    await invite.getByRole('checkbox', { name: /Minh/ }).check()
    await invite.getByRole('button', { name: 'Gửi lời mời' }).click()
    await expect(invite).toHaveCount(0)
    await expect(a.getByRole('list', { name: 'Lời mời đang chờ' })).toContainText('Minh')

    await b.goto('/trips')
    await b
      .getByRole('region', { name: 'Lời mời tham gia chuyến đi' })
      .getByRole('button', { name: 'Chấp nhận lời mời vào Hội An 2 ngày' })
      .click()
    await expect(b).toHaveURL(new RegExp(`/trips/${trip.id}$`))
    await expect(b.getByRole('heading', { name: 'Hội An 2 ngày' })).toBeVisible()
    const day1 = b.getByRole('region', { name: /^Ngày 1/ })
    await expect(day1.getByRole('button', { name: '+ Thêm hoạt động' })).toBeVisible()

    // Bước 2: Minh chuyển "Phố cổ Hội An" sang Ngày 2 bằng ô chọn (cách thay kéo thả, NFR-005).
    await day1.getByLabel('Chuyển Phố cổ Hội An sang ngày…').selectOption({ label: 'Ngày 2' })
    await expect(b.getByRole('region', { name: /^Ngày 2/ })).toContainText('Phố cổ Hội An')
    await a.reload()
    await expect(a.getByRole('region', { name: /^Ngày 2/ })).toContainText('Phố cổ Hội An')

    // Bước 3: Lan lưu phiên bản; Minh xoá "Ăn trưa"; Lan khôi phục và "Ăn trưa" trở lại.
    await a.getByRole('button', { name: 'Phiên bản', exact: true }).click()
    const versions = a.getByRole('region', { name: 'Phiên bản lịch trình' })
    await versions.getByRole('button', { name: 'Lưu phiên bản' }).click()
    await expect(versions.getByText('Phiên bản 1')).toBeVisible()

    await b.reload()
    await b.getByRole('button', { name: 'Xoá Ăn trưa' }).click()
    await b
      .getByRole('dialog', { name: 'Xoá hoạt động?' })
      .getByRole('button', { name: 'Xoá' })
      .click()
    await expect(b.getByText('Ăn trưa')).toHaveCount(0)

    await a.reload()
    await expect(a.getByText('Ăn trưa')).toHaveCount(0)
    await a.getByRole('button', { name: 'Phiên bản', exact: true }).click()
    await versions.getByRole('button', { name: 'Khôi phục phiên bản 1' }).click()
    await a
      .getByRole('dialog', { name: 'Khôi phục phiên bản 1?' })
      .getByRole('button', { name: 'Khôi phục' })
      .click()
    await expect(a.getByRole('region', { name: /^Ngày 1/ })).toContainText('Ăn trưa')
    await expect(versions.getByRole('listitem')).toHaveCount(2)
    await expect(versions).toContainText('Tự lưu trước khi khôi phục')

    // Bước 4: hai tab của Lan cùng sửa tên; tab sau nhận 412 và tải lại.
    const second = await a.context().newPage()
    errors.push(consoleErrors(second))
    await second.goto(`/trips/${trip.id}`)
    await expect(second.getByRole('heading', { name: 'Hội An 2 ngày' })).toBeVisible()
    await a.getByRole('button', { name: 'Sửa', exact: true }).click()
    await a
      .getByRole('dialog', { name: 'Sửa chuyến đi' })
      .getByLabel('Tên chuyến đi')
      .fill('Hội An nhà Lan')
    await a
      .getByRole('dialog', { name: 'Sửa chuyến đi' })
      .getByRole('button', { name: 'Lưu' })
      .click()
    await expect(a.getByRole('heading', { name: 'Hội An nhà Lan' })).toBeVisible()
    await second.getByRole('button', { name: 'Sửa', exact: true }).click()
    const late = second.getByRole('dialog', { name: 'Sửa chuyến đi' })
    await late.getByLabel('Tên chuyến đi').fill('Hội An của tab hai')
    await late.getByRole('button', { name: 'Lưu' }).click()
    await expect(second.getByRole('alert')).toContainText('Chuyến đi vừa được người khác sửa')
    await expect(second.getByRole('heading', { name: 'Hội An nhà Lan' })).toBeVisible()
    await second.close()

    // Bước 5: Lan đổi Minh sang Chỉ xem; Minh tải lại thì không còn nút thêm hoạt động.
    await a.getByRole('tab', { name: 'Thành viên' }).click()
    await a.getByRole('combobox', { name: /^Vai trò của Minh/ }).selectOption('VIEWER')
    await expect(a.getByRole('combobox', { name: /^Vai trò của Minh/ })).toHaveValue('VIEWER')
    await b.reload()
    await expect(b.getByRole('heading', { name: 'Hội An nhà Lan' })).toBeVisible()
    await expect(b.getByRole('button', { name: '+ Thêm hoạt động' })).toHaveCount(0)

    // TC-021: người chỉ xem vẫn sao chép được; bản sao là Trip nháp của Minh.
    await b.getByRole('button', { name: 'Sao chép' }).click()
    await expect(b.getByRole('heading', { name: 'Hội An nhà Lan (bản sao)' })).toBeVisible()
    await expect(b).not.toHaveURL(new RegExp(`/trips/${trip.id}$`))
    await expect(b.getByRole('status', { name: 'Trạng thái' })).toHaveText('Nháp')
    await expect(b.getByRole('region', { name: /^Ngày 2/ })).toContainText('Phố cổ Hội An')
    await expect(b.getByRole('region', { name: /^Ngày 1/ })).toContainText('Ăn trưa')
    await expect(b.getByRole('button', { name: '+ Thêm hoạt động' }).first()).toBeVisible()

    // Bước 6: người ngoài mở link thấy "Không tìm thấy".
    const khoa = await newPerson(browser, 'Khoa')
    await khoa.page.goto(`/trips/${trip.id}`)
    await expect(khoa.page.getByRole('heading', { name: 'Không tìm thấy chuyến đi' })).toBeVisible()
    expect(errors.flat()).toEqual([])
  })
})
