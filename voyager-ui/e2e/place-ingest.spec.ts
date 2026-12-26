import { expect, test } from '@playwright/test'
import { ingestFixture, ingestToken } from './ingest'

/**
 * place-ingest: nạp fixture OSM Đà Nẵng rồi xem Place trên Explore. Tên test theo TC của
 * docs/features/place-ingest/06-testcases.md. `npm run e2e:stack` sinh fixture, cho place-service
 * nạp từ file đó và đưa token ngẫu nhiên của lần chạy vào INGEST_ADMIN_TOKEN.
 */
const OSM_CREDIT = '© OpenStreetMap contributors'

test.describe('place-ingest', () => {
  test('TC-030 tìm Place nạp từ fixture và thấy OSM Attribution', async ({ page, request }) => {
    const token = ingestToken()
    test.skip(token.length < 32, 'cần stack bật bằng npm run e2e:stack (token place-ingest)')
    await ingestFixture(request, token)

    // (2) Hội An, "faifo"
    await page.goto('/explore')
    await page.getByRole('group', { name: 'Bộ lọc' }).getByRole('radio', { name: 'Hội An' }).check()
    await expect(page).toHaveURL(/[?&]destination=HOI_AN/)
    const box = page.getByRole('searchbox', { name: 'Tìm địa điểm' })
    await box.fill('faifo')
    await box.press('Enter')
    const faifo = page.getByRole('link', { name: /Faifo Coffee/ })
    await expect(faifo).toBeVisible()
    await expect(page.getByRole('link', { name: OSM_CREDIT })).toBeVisible()

    // (3) chi tiết Faifo Coffee: seed được gộp, nhận toạ độ từ OSM
    await faifo.click()
    await expect(page.getByRole('heading', { name: 'Faifo Coffee' })).toBeVisible()
    await expect(page.getByRole('link', { name: OSM_CREDIT })).toHaveAttribute(
      'href',
      'https://www.openstreetmap.org/copyright',
    )
    await page.goBack()
    await expect(page).toHaveURL(/[?&]q=faifo/)

    // (3) Place CREATED của fixture: chưa có mô tả, có website
    await page.goto('/explore?q=quan+mot')
    await page.getByRole('link', { name: /\[TEST\] Quán Một/ }).click()
    await expect(page.getByRole('heading', { name: '[TEST] Quán Một' })).toBeVisible()
    await expect(page.getByText('Chưa có mô tả')).toBeVisible()
    await expect(page.getByRole('link', { name: 'https://quanmot.example.vn' })).toHaveAttribute(
      'rel',
      'noopener noreferrer',
    )
    await expect(page.getByRole('link', { name: OSM_CREDIT })).toBeVisible()

    // (4) link cũ ?area= được đổi
    await page.goto('/explore?area=HOI_AN')
    await expect(page).toHaveURL(/\/explore\?destination=HOI_AN$/)
  })
})
