import { expect, test, type Page } from '@playwright/test'
import { numbered } from './pictures'
import { api, befriend, bell, lines, newModerator, newPerson, newTab, sideways } from './posts'

/** Cần cả stack. US-008 cần thêm KEYCLOAK_ADMIN_PASSWORD. */

test.describe.configure({ timeout: 150_000 })

/** Mỗi test một địa điểm riêng của seed, để không giẫm số đếm của nhau. */
const place = (end: string) => `3f6c1a52-0d1e-4c52-9a51-6b1d2e7a${end}`

/** Database không được dọn giữa các lần chạy: nhận xét phải tìm lại được đúng của lần này. */
const unique = (text: string) => `${text} ${Math.random().toString(36).slice(2, 8)}`

interface Rating {
  count: number
  criteria: { code: string }[]
}

const ratingOf = (page: Page, placeId: string) =>
  api<Rating>(page, 'GET', `/places/${placeId}/rating`)
const nameOf = async (page: Page, placeId: string) =>
  (await api<{ name: string }>(page, 'GET', `/places/${placeId}`)).name

/** Dữ liệu nền: một đánh giá chấm cùng số sao cho mọi tiêu chí. */
async function review(page: Page, placeId: string, stars: number, comment: string, more?: object) {
  const { criteria } = await ratingOf(page, placeId)
  await api(page, 'POST', '/reviews', {
    reviewId: crypto.randomUUID(),
    placeId,
    scores: Object.fromEntries(criteria.map(({ code }) => [code, stars])),
    comment,
    tags: [],
    visitedMonth: null,
    photoIds: [],
    aiAllowed: true,
    aiNoticeVersion: 1,
    ...more,
  })
}

const section = (page: Page) => page.getByRole('region', { name: 'Đánh giá cộng đồng Voyager' })
/** Cả trang địa điểm cũng là một article, nên chỉ tìm trong khối đánh giá. */
const card = (page: Page, comment: string) =>
  section(page).getByRole('article').filter({ hasText: comment })
const counted = (page: Page, count: number) =>
  section(page).getByText(`${count} đánh giá`, { exact: true })
const newest = (page: Page) =>
  section(page).getByRole('combobox', { name: 'Sắp xếp' }).selectOption({ label: 'Mới nhất' })
const aiSwitch = (scope: ReturnType<typeof section>) =>
  scope.getByRole('switch', { name: /^Cho phép AI đọc/ })
const form = (page: Page, title = 'Viết đánh giá') => page.getByRole('dialog', { name: title })
const criteriaOf = (page: Page, title?: string) =>
  form(page, title)
    .locator('fieldset')
    .filter({ has: page.locator('input[type="radio"]') })

/** Mở form, chấm cùng số sao cho mọi tiêu chí và viết nhận xét. */
async function write(page: Page, placeId: string, stars: number, comment: string) {
  const { criteria } = await ratingOf(page, placeId)
  await section(page).getByRole('button', { name: 'Viết đánh giá' }).click()
  const groups = criteriaOf(page)
  await expect(groups).toHaveCount(criteria.length)
  for (const group of await groups.all()) {
    await group
      .locator('label')
      .nth(stars - 1)
      .click()
  }
  await form(page).getByRole('textbox', { name: 'Nhận xét' }).fill(comment)
}

async function fits(page: Page, name: string) {
  const sizes = [
    [390, 844],
    [900, 800],
    [1366, 768],
    [1920, 1080],
    [2560, 1440],
  ]
  for (const [width, height] of sizes) {
    await page.setViewportSize({ width, height })
    expect(await sideways(page), `${name} cuộn ngang ở ${width}px`).toBeLessThanOrEqual(0)
    await page.screenshot({ path: `test-results/reviews/${name}-${width}.png` })
  }
  await page.setViewportSize({ width: 1280, height: 720 })
}

test('US-001 viết đánh giá thì điểm của nơi đó đổi', async ({ browser }) => {
  const id = place('0019')
  const { page } = await newPerson(browser, 'Viet')
  const { count } = await ratingOf(page, id)
  const comment = unique('Phòng sạch, nhân viên nhiệt tình')

  await page.goto(`/places/${id}`)
  await write(page, id, 4, comment)
  await form(page).getByText('Yên tĩnh', { exact: true }).click()
  await fits(page, 'us001-form')
  await form(page).getByRole('button', { name: 'Đăng', exact: true }).click()

  await expect(form(page)).toHaveCount(0)
  await expect(card(page, comment)).toContainText('Yên tĩnh')
  await expect(counted(page, count + 1)).toBeVisible()
  await expect(
    page.getByRole('link', { name: new RegExp(`★ · ${count + 1} đánh giá$`) }),
  ).toBeVisible()
  await fits(page, 'us001')
})

test('US-002 khách đọc, lọc và sắp xếp đánh giá mà không phải đăng nhập', async ({ browser }) => {
  const id = place('0101')
  const writer = await newPerson(browser, 'Viet')
  const comment = unique('Nước trong, cát mịn')
  await review(writer.page, id, 5, comment)

  const guest = await newTab(browser)
  const keycloak: string[] = []
  guest.on('request', (request) => {
    if (request.url().includes('localhost:8180')) keycloak.push(request.url())
  })
  await guest.goto(`/places/${id}`)
  const positive = section(guest).getByRole('button', { name: 'Tích cực', exact: true })
  await positive.click()
  await expect(positive).toHaveAttribute('aria-pressed', 'true')
  await newest(guest)
  await expect(section(guest).getByRole('article').first()).toContainText(comment)
  await expect(card(guest, comment)).toContainText(writer.name)
  await fits(guest, 'us002')
  expect(keycloak, 'khách không bị đưa đi đăng nhập').toEqual([])
})

test('US-003 sửa rồi xoá đánh giá của mình', async ({ browser }) => {
  const id = place('0020')
  const { page } = await newPerson(browser, 'Viet')
  const { count } = await ratingOf(page, id)
  const comment = unique('Vị trí tiện đi lại')
  await review(page, id, 4, comment)

  await page.goto(`/places/${id}`)
  const mine = card(page, comment)
  await mine.getByRole('button', { name: 'Sửa', exact: true }).click()
  await criteriaOf(page, 'Sửa đánh giá').first().locator('label').nth(1).click()
  await form(page, 'Sửa đánh giá').getByRole('button', { name: 'Lưu', exact: true }).click()
  await expect(form(page, 'Sửa đánh giá')).toHaveCount(0)
  await expect(mine).toContainText('Đã chỉnh sửa')
  await expect(mine.getByRole('img', { name: /: 2 trên 5 sao$/ })).toHaveCount(1)
  await fits(page, 'us003')

  await mine.getByRole('button', { name: 'Xoá', exact: true }).click()
  await page
    .getByRole('dialog', { name: 'Xoá đánh giá?' })
    .getByRole('button', { name: 'Xoá', exact: true })
    .click()
  await expect(mine).toHaveCount(0)
  await expect(counted(page, count)).toBeVisible()
  await expect(section(page).getByRole('button', { name: 'Viết đánh giá' })).toBeVisible()
})

test('US-004 khám phá lọc Từ 4 sao, xếp Đánh giá cao rồi mở địa điểm', async ({ browser }) => {
  const id = place('0018')
  const { page } = await newPerson(browser, 'Viet')
  await review(page, id, 5, unique('Cà phê thơm, chỗ ngồi thoáng'))
  const name = await nameOf(page, id)

  await page.goto('/explore')
  const fourUp = page.getByRole('button', { name: 'Từ 4 sao' })
  await fourUp.click()
  await expect(fourUp).toHaveAttribute('aria-pressed', 'true')
  await page.getByLabel('Sắp xếp').selectOption({ label: 'Đánh giá cao' })
  await expect(page).toHaveURL(/minRating=4&sort=RATING/)
  const found = page.locator(`a[href="/places/${id}"]`)
  await expect(found).toContainText(name)
  await expect(found).toContainText(/\d đánh giá/)
  await fits(page, 'us004')

  await found.click()
  await expect(page).toHaveURL(new RegExp(`/places/${id}$`))
  await expect(page.getByRole('heading', { level: 1, name })).toBeVisible()
})

test('US-005 bấm Có rồi đổi sang Không ở đánh giá của người khác', async ({ browser }) => {
  const id = place('0017')
  const writer = await newPerson(browser, 'Viet')
  const comment = unique('Quán yên, ngồi làm việc được')
  await review(writer.page, id, 4, comment)
  const { page } = await newPerson(browser, 'Doc')

  await page.goto(`/places/${id}`)
  await newest(page)
  const theirs = card(page, comment)
  const yes = theirs.getByRole('button', { name: 'Có', exact: true })
  const no = theirs.getByRole('button', { name: 'Không', exact: true })
  const vote = async (button: typeof yes) => {
    await Promise.all([page.waitForResponse((it) => it.url().endsWith('/vote')), button.click()])
    await expect(button).toHaveAttribute('aria-pressed', 'true')
  }
  await vote(yes)
  await expect(theirs).toContainText('1 người thấy hữu ích')
  await vote(no)
  await expect(yes).toHaveAttribute('aria-pressed', 'false')
  await expect(theirs).not.toContainText('người thấy hữu ích')

  await page.reload()
  await newest(page)
  await expect(no).toHaveAttribute('aria-pressed', 'true')
  await expect(yes).toHaveAttribute('aria-pressed', 'false')
  await fits(page, 'us005')
})

test('US-006 đăng đánh giá kèm 2 ảnh, thấy khung chờ rồi thấy ảnh', async ({ browser }) => {
  const id = place('0118')
  const { page } = await newPerson(browser, 'Viet')
  const comment = unique('Ảnh chụp từ ban công phòng')

  await page.goto(`/places/${id}`)
  await write(page, id, 4, comment)
  await form(page)
    .locator('input[type="file"]')
    .setInputFiles(await numbered(page, 2))
  await form(page).getByRole('button', { name: 'Đăng', exact: true }).click()

  const mine = card(page, comment)
  await expect(mine.getByText('Đang xử lý ảnh').first()).toBeVisible()
  const first = mine.getByRole('button', { name: 'Xem ảnh 1 trên 2' })
  await expect(first).toBeVisible({ timeout: 40_000 })
  await expect(mine.getByRole('button', { name: 'Xem ảnh 2 trên 2' })).toBeVisible({
    timeout: 40_000,
  })
  await first.scrollIntoViewIfNeeded()
  await expect
    .poll(() =>
      mine
        .locator('img[data-picture]')
        .evaluateAll(
          (all) =>
            (all as HTMLImageElement[]).filter((it) => it.complete && it.naturalWidth > 0).length,
        ),
    )
    .toBe(2)
  await fits(page, 'us006')
  await first.click()
  await expect(page.getByRole('dialog', { name: 'Xem ảnh' })).toBeVisible()
})

test('US-007 xem tab Đánh giá ở hồ sơ một người bạn', async ({ browser }) => {
  const writer = await newPerson(browser, 'Viet')
  const high = unique('Biển đẹp, sạch, đáng quay lại')
  const low = unique('Đông quá, khó tìm chỗ ngồi')
  await review(writer.page, place('0007'), 5, high)
  await review(writer.page, place('0008'), 2, low)
  const reader = await newPerson(browser, 'Ban')
  await befriend(reader, writer)

  const { page } = reader
  await page.goto(`/u/${writer.username}`)
  await page
    .getByRole('navigation', { name: 'Mục hồ sơ' })
    .getByRole('link', { name: 'Đánh giá', exact: true })
    .click()
  const cards = page.getByRole('article').filter({ has: page.locator('a[href^="/places/"]') })
  await expect(cards).toHaveCount(2)
  await expect(cards.nth(0)).toContainText(low)
  await page.getByLabel('Sắp xếp').selectOption({ label: 'Cao nhất' })
  await expect(cards.nth(0)).toContainText(high)
  await expect(cards.nth(1)).toContainText(low)
  await expect(cards.nth(0)).toContainText(await nameOf(page, place('0007')))
  await fits(page, 'us007')
})

test('US-008 người kiểm duyệt gỡ đánh giá, người viết được báo', async ({ browser }) => {
  const id = place('0006')
  const { page } = await newPerson(browser, 'Viet')
  const comment = unique('Bài này sẽ bị gỡ khi kiểm duyệt')
  await review(page, id, 3, comment)
  const name = await nameOf(page, id)
  await page.goto('/')

  const moderator = await newModerator(browser)
  await moderator.goto(`/places/${id}`)
  await newest(moderator)
  const theirs = card(moderator, comment)
  await theirs.getByRole('button', { name: 'Gỡ', exact: true }).click()
  await moderator
    .getByRole('dialog', { name: 'Gỡ đánh giá này?' })
    .getByRole('button', { name: 'Gỡ', exact: true })
    .click()
  await expect(theirs).toHaveCount(0)

  await bell(page).click()
  const line = lines(page).filter({ hasText: `Đánh giá của bạn về ${name} đã bị gỡ` })
  await expect(line.first()).toBeVisible({ timeout: 25_000 })
  await fits(page, 'us008')
  await line.first().locator('a, button').first().click()
  await expect(page).toHaveURL(new RegExp(`/places/${id}$`))
  await expect(page.getByRole('heading', { level: 1, name })).toBeVisible()
})

test('US-009 tắt công tắc AI lúc viết thì mở lại vẫn tắt', async ({ browser }) => {
  const id = place('0117')
  const { page } = await newPerson(browser, 'Viet')
  const comment = unique('Không muốn AI đọc đánh giá này')

  await page.goto(`/places/${id}`)
  await write(page, id, 4, comment)
  await expect(aiSwitch(form(page))).toBeChecked()
  await aiSwitch(form(page)).uncheck()
  await form(page).getByRole('button', { name: 'Đăng', exact: true }).click()
  await expect(card(page, comment)).toBeVisible()
  await expect(aiSwitch(section(page))).not.toBeChecked()

  await page.reload()
  await expect(aiSwitch(section(page))).not.toBeChecked()
  await card(page, comment).getByRole('button', { name: 'Sửa', exact: true }).click()
  await expect(aiSwitch(form(page, 'Sửa đánh giá'))).not.toBeChecked()
  await fits(page, 'us009')
})
