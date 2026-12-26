import { expect, test } from '@playwright/test'
import { ingestFixture, ingestToken } from './ingest'

/**
 * place-coverage: danh mục mới và ảnh của Place nạp từ OSM. Tên test theo TC của
 * docs/features/place-coverage/06-testcases.md. `npm run e2e:stack` sinh fixture (CoverageFixture).
 */
test.describe('place-coverage', () => {
  test('TC-014 lọc Làng bản thấy Lô Lô Chải', async ({ page, request }) => {
    const token = ingestToken()
    test.skip(token.length < 32, 'cần stack bật bằng npm run e2e:stack (token place-ingest)')
    await ingestFixture(request, token)

    await page.goto('/explore')
    const filters = page.getByRole('group', { name: 'Bộ lọc' })
    for (const label of ['Thiên nhiên', 'Chợ', 'Làng bản']) {
      await expect(filters.getByRole('checkbox', { name: label })).toBeVisible()
    }
    await filters.getByRole('checkbox', { name: 'Làng bản' }).check()
    await expect(page).toHaveURL(/[?&]category=VILLAGE/)
    const place = page.getByRole('link', { name: /Lô Lô Chải/ })
    await expect(place).toBeVisible()

    // (2) Ảnh tự soạn: resolver đọc metadata từ Commons giả, job ảnh tải về bucket (≤ 120 s).
    await place.click()
    await expect(page.getByRole('heading', { name: 'Lô Lô Chải' })).toBeVisible()
    const credit = page.getByText(/Ảnh: NKSTTSSHNVN/)
    await expect(async () => {
      await page.reload()
      await expect(credit).toBeVisible({ timeout: 2_000 })
    }).toPass({ timeout: 120_000, intervals: [3_000] })
    const figure = page.locator('figure').filter({ has: credit })
    await expect(figure.getByRole('link', { name: 'CC BY-SA 4.0' })).toHaveAttribute(
      'href',
      'https://creativecommons.org/licenses/by-sa/4.0/',
    )
    await expect(figure.getByRole('link', { name: 'Nguồn' })).toHaveAttribute(
      'href',
      /^http:\/\/127\.0\.0\.1:18089\/wiki\/File:/,
    )
    await expect(figure.getByRole('img', { name: 'Lô Lô Chải' })).toHaveAttribute(
      'src',
      /voyager-places/,
    )
    await expect(page.getByRole('link', { name: '© OpenStreetMap contributors' })).toBeVisible()
  })
})
