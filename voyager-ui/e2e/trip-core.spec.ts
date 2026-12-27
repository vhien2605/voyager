import { expect, test } from '@playwright/test'
import { api, newPerson } from './posts'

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

test.describe('trip-core', () => {
  test('TC-019 (bước 1–2) lập chuyến đi Hội An 2 ngày và mở nó', async ({ browser }) => {
    const lan = await newPerson(browser, 'Lan')
    const page = lan.page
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

    await page.getByRole('link', { name: 'Chuyến đi của tôi' }).click()
    const card = page.getByRole('link', { name: /Hội An 2 ngày/ })
    await expect(card).toContainText('Nháp')
    await expect(card).toContainText('Chủ chuyến đi')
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
})
