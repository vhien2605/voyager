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
    await expect(page.getByRole('link', { name: /Lô Lô Chải/ })).toBeVisible()
  })
})
