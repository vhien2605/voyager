import { expect, test, type Page } from '@playwright/test'

/**
 * M02 Khám phá địa điểm, khách chưa đăng nhập. Tên test theo TC của
 * docs/features/place-explore/06-testcases.md. TC-041 là người đã đăng nhập.
 */
test.describe('place-explore (khách)', () => {
  test('TC-039 khách tìm, lọc và mở chi tiết', async ({ page }) => {
    const toKeycloak: string[] = []
    const unauthorized: string[] = []
    page.on('request', (r) => {
      if (r.url().includes('localhost:8180')) toKeycloak.push(r.url())
    })
    page.on('response', (r) => {
      if (r.status() === 401) unauthorized.push(r.url())
    })

    await page.goto('/explore')
    const box = page.getByRole('searchbox', { name: 'Tìm địa điểm' })
    await box.fill('hoi an')
    await box.press('Enter')

    await expect(page).toHaveURL(/[?&]q=hoi\+an/)
    const filters = page.getByRole('group', { name: 'Bộ lọc' })
    await filters.getByRole('checkbox', { name: 'Văn hoá' }).check()
    await expect(page).toHaveURL(/[?&]category=CULTURE/)
    await filters.getByRole('radio', { name: 'Hội An' }).check()
    await expect(page).toHaveURL(/[?&]destination=HOI_AN/)
    await page.getByRole('link', { name: /Phố cổ Hội An/ }).click()

    await expect(page.getByRole('heading', { name: 'Phố cổ Hội An' })).toBeVisible()
    await expect(page.getByRole('table', { name: 'Giờ mở cửa' })).toBeVisible()
    await expect(page.getByText(/Giờ mở cửa và giá vé có thể thay đổi/)).toBeVisible()
    expect(page.url()).not.toContain('/realms/')
    expect(toKeycloak).toEqual([])
    expect(unauthorized).toEqual([])
  })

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

const submit = (page: Page) =>
  page.locator('button[type=submit], input[type=submit]').first().click()

test.describe('place-explore (đã đăng nhập)', () => {
  test('TC-041 người đã đăng nhập duyệt Explore không bị mất phiên', async ({ page }) => {
    const password = process.env.SEED_PASSWORD
    test.skip(!password, 'Cần SEED_PASSWORD từ infra/.env')
    const unauthorized: string[] = []
    page.on('response', (r) => {
      if (r.status() === 401) unauthorized.push(r.url())
    })

    await page.goto('/profile')
    await page.locator('#username').fill('user@voyager.test')
    await page.locator('#password').fill(password!)
    await submit(page)
    await expect(page.getByText('user@voyager.test')).toBeVisible()

    await page.getByRole('link', { name: 'Khám phá' }).click()
    const box = page.getByRole('searchbox', { name: 'Tìm địa điểm' })
    await box.fill('my khe')
    await box.press('Enter')
    await page.getByRole('link', { name: /Bãi biển Mỹ Khê/ }).click()
    await expect(page.getByRole('heading', { name: 'Bãi biển Mỹ Khê' })).toBeVisible()
    await expect(page.getByRole('table', { name: 'Giờ mở cửa' })).toContainText('Mở cả ngày')

    // Tải lại trang hồ sơ: phiên vẫn còn, không phải đăng nhập lại (EC-012).
    await page.goto('/profile')
    await expect(page.getByText('user@voyager.test')).toBeVisible()
    await expect(page.locator('#username')).toHaveCount(0)
    expect(unauthorized).toEqual([])
  })
})
