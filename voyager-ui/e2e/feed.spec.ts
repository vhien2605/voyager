import { expect, test, type Page } from '@playwright/test'
import { login } from './people'
import { api, befriend, newPerson, newTab, publish } from './posts'

/** Cần cả stack. */

const cards = (page: Page) => page.getByRole('article', { name: /^Bài viết của / })
const invitation = (page: Page) => page.getByRole('region', { name: 'Bạn thích đi đâu, làm gì?' })
const switchOf = (page: Page) => page.getByRole('switch', { name: /^Cá nhân hoá bảng tin/ })
const authors = (page: Page) =>
  cards(page).evaluateAll((all) =>
    all.map((it) => it.getAttribute('aria-label')!.replace('Bài viết của ', '')),
  )
const addresses = (page: Page) =>
  cards(page).evaluateAll((all) =>
    all.map((it) => it.querySelector('header a[href^="/posts/"]')!.getAttribute('href')!),
  )
/** Cuộn xuống cuối; trang kế tự tải. */
const toEnd = (page: Page) => page.evaluate(() => scrollTo(0, document.body.scrollHeight))

test('TC-020 người mới: thẻ mời, bảng tin xen kẽ, công tắc, theo dõi, xem hết, mở quá lâu', async ({
  browser,
}) => {
  test.setTimeout(420_000)
  const m = Date.now()
  const friend = await newPerson(browser, `Than${m}`)
  const strangers = []
  for (const i of [1, 2, 3]) strangers.push(await newPerson(browser, `La${i}x${m}`))
  const mine: string[] = []
  for (const who of strangers) {
    for (const i of [1, 2, 3]) mine.push(await publish(who.page, `đi biển lần ${i} ${m}`))
  }
  const ofFriend: string[] = []
  for (const i of [1, 2, 3]) ofFriend.push(await publish(friend.page, `bạn kể ${i} ${m}`))
  mine.push(...ofFriend)

  // Người chưa quen ai: bảng tin không trống và có thẻ mời.
  const n = await newPerson(browser, 'Moi')
  const page = n.page
  await page.goto('/')
  await expect(cards(page).first()).toBeVisible()
  await expect(page.getByText('Bạn chưa có bạn bè')).toBeVisible()
  const invite = invitation(page)
  await expect(invite.getByRole('button', { name: 'Lưu', exact: true })).toHaveAttribute(
    'aria-disabled',
    'true',
  )
  await invite.getByRole('checkbox', { name: 'Biển' }).check()
  await invite.getByRole('button', { name: 'Lưu', exact: true }).click()
  await expect(invite).toHaveCount(0)
  await expect(cards(page).first()).toBeVisible()
  await page.getByRole('link', { name: 'Cá nhân hoá bảng tin' }).click()
  await expect(page).toHaveURL(/\/preferences$/)
  await expect(page.getByRole('checkbox', { name: 'Biển' })).toBeChecked()
  await expect(switchOf(page)).toBeChecked()
  await page.goto('/')
  await expect(cards(page).first()).toBeVisible()
  await expect(invite).toHaveCount(0)

  // Một bạn: vị trí lẻ là người quen (mới nhất trước), vị trí chẵn là đề xuất (N1).
  await befriend(n, friend)
  const text = (i: number) => `bạn kể ${i} ${m}`
  const mixed = async (order: number[]) => {
    await page.goto('/')
    for (const [i, post] of order.entries()) {
      await expect(cards(page).nth(2 * i)).toContainText(text(post))
    }
    await expect.poll(() => cards(page).count()).toBeGreaterThanOrEqual(6)
    const names = (await authors(page)).slice(0, 6)
    for (const i of [1, 3, 5]) {
      expect([friend.name, n.name], `vị trí ${i + 1} là bài đề xuất`).not.toContain(names[i])
    }
  }
  await mixed([3, 2, 1])

  // Bày tỏ cảm xúc rồi tải lại: bài đó xuống sau bài chưa đụng tới (N2).
  await api(page, 'PUT', `/posts/${ofFriend[2]}/reaction`, { kind: 'LIKE' })
  await mixed([2, 1, 3])

  // Tắt cá nhân hoá: lần mở kế tiếp chỉ còn mới nhất trước (N9); máy khác thấy cùng lựa chọn.
  await page.goto('/preferences')
  const flip = async () => {
    await Promise.all([
      page.waitForResponse((it) => it.url().endsWith('/preferences/personalization')),
      switchOf(page).click(),
    ])
  }
  await flip()
  await expect(switchOf(page)).not.toBeChecked()
  await mixed([3, 2, 1])
  const second = await newTab(browser)
  await login(second, n.email)
  await second.goto('/preferences')
  await expect(switchOf(second)).not.toBeChecked()
  await second.context().close()
  await page.goto('/preferences')
  await flip()
  await expect(switchOf(page)).toBeChecked()
  await mixed([2, 1, 3])

  // Theo dõi từ thẻ: nút đổi ngay, bài giữ chỗ; lần tải sau bài của họ thuộc người quen (N11).
  const offered = cards(page)
    .filter({ hasText: `đi biển` })
    .filter({ hasText: String(m) })
    .filter({ has: page.getByRole('button', { name: 'Theo dõi', exact: true }) })
    .first()
  await expect(offered).toBeVisible()
  const followed = (await offered.getAttribute('aria-label'))!
  const where = (await offered.locator('header a[href^="/posts/"]').getAttribute('href'))!
  const before = (await addresses(page)).indexOf(where)
  const same = cards(page).filter({ has: page.locator(`header a[href="${where}"]`) })
  await same.getByRole('button', { name: 'Theo dõi', exact: true }).click()
  await expect(same.getByRole('button', { name: 'Đang theo dõi' })).toBeVisible()
  expect((await addresses(page)).indexOf(where)).toBe(before)
  await page.reload()
  const theirs = page.getByRole('article', { name: followed, exact: true })
  await expect(theirs.first()).toBeVisible()
  await expect(theirs.getByRole('button', { name: /theo dõi/i })).toHaveCount(0)

  // Kéo tới hết: không bài nào hai lần, không sót bài nào của test này.
  await expect
    .poll(
      async () => {
        await toEnd(page)
        return page.getByText('Bạn đã xem hết').count()
      },
      { timeout: 180_000, intervals: [500] },
    )
    .toBe(1)
  const seen = await addresses(page)
  expect(new Set(seen).size, 'bài lặp').toBe(seen.length)
  for (const id of mine) expect(seen, 'bài bị sót').toContain(`/posts/${id}`)

  // Trang kế của một lần mở quá lâu: mời tải lại.
  const later = (url: URL) => url.pathname === '/api/feed' && url.searchParams.has('cursor')
  await page.route(later, (route) => route.fulfill({ status: 410, json: { code: 'FEED_EXPIRED' } }))
  await page.goto('/friends')
  await page.goto('/')
  await expect(cards(page).first()).toBeVisible()
  await expect(async () => {
    await toEnd(page)
    await expect(page.getByText(/^Bảng tin đã mở quá lâu/)).toBeVisible({ timeout: 1_000 })
  }).toPass({ timeout: 30_000 })
  await page.unroute(later)
  await page.getByRole('button', { name: 'Tải lại', exact: true }).click()
  await expect(cards(page).first()).toBeVisible()
  await expect(page.getByText(/^Bảng tin đã mở quá lâu/)).toHaveCount(0)
})

test('TC-020 bấm "Để sau" thì thẻ mời không hiện lại ở máy nào', async ({ browser }) => {
  const n = await newPerson(browser, 'Sau')
  await n.page.goto('/')
  await invitation(n.page).getByRole('button', { name: 'Để sau' }).click()
  await expect(invitation(n.page)).toHaveCount(0)
  const second = await newTab(browser)
  await login(second, n.email)
  await Promise.all([second.waitForResponse('**/api/users/me'), second.goto('/')])
  await expect(second.getByRole('heading', { name: 'Bảng tin' })).toBeVisible()
  await expect(second.getByRole('link', { name: 'Cá nhân hoá bảng tin' })).toBeVisible()
  await expect(invitation(second)).toHaveCount(0)
})
