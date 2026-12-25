import { expect, test } from '@playwright/test'

/**
 * M02 Khám phá địa điểm, khách chưa đăng nhập. Tên test theo TC của
 * docs/features/place-explore/06-testcases.md. TC-039 và TC-041 được thêm ở TASK-004, TASK-008.
 */
test.describe('place-explore (khách)', () => {
  test('TC-040 lỗi quan trọng của khách: địa điểm lạ và API khác vẫn cần đăng nhập', async ({
    page,
  }) => {
    await page.goto(`/places/${crypto.randomUUID()}`)

    await expect(page.getByRole('heading', { name: 'Không tìm thấy địa điểm' })).toBeVisible()
    expect(page.url()).not.toContain(':8180')

    expect((await page.request.post('/api/places')).status()).toBe(401)
    expect((await page.request.get('/api/users/me')).status()).toBe(401)
  })

  test('TC-040 (đường chính) mở chi tiết một Place của seed mà không cần đăng nhập', async ({
    page,
  }) => {
    await page.goto('/places/3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0101')

    await expect(page.getByRole('heading', { name: 'Bãi biển Mỹ Khê' })).toBeVisible()
    await expect(page.getByRole('table', { name: 'Giờ mở cửa' })).toContainText('Mở cả ngày')
    await expect(page.getByText(/Giờ mở cửa và giá vé có thể thay đổi/)).toBeVisible()
    expect(page.url()).not.toContain(':8180')
  })
})
