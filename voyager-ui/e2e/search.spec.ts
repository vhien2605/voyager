import { expect, test, type Page } from '@playwright/test'
import { login } from './people'
import { api, befriend, card, newModerator, newPerson, newTab, publish, type Person } from './posts'

/** Cần cả stack. Hashtag chỉ vào gợi ý và thịnh hành sau lượt đếm (tối đa 5 phút, NFR-005).
 *  Test có Moderator cần KEYCLOAK_ADMIN_PASSWORD (infra/.env). */

const searchUrl = (q: string, tab = 'all') =>
  `/search#${new URLSearchParams(tab === 'all' ? { q } : { q, tab })}`
const box = (page: Page) => page.getByRole('combobox', { name: 'Tìm kiếm' })
const results = (page: Page) => page.getByRole('article', { name: /^Bài viết của / })
const people = (page: Page) => page.getByRole('region', { name: 'Mọi người' })
const tagList = (page: Page) => page.getByRole('region', { name: 'Hashtag' })
const trending = (page: Page) => page.getByRole('region', { name: 'Đang thịnh hành' })
const tabLink = (page: Page, name: string) =>
  page.getByRole('navigation', { name: 'Loại kết quả' }).getByRole('link', { name })
const history = (page: Page) => page.getByRole('grid', { name: 'Tìm kiếm gần đây' })

/** Bài tìm được cho `q` đúng bằng các câu trong `texts`. */
async function finds(page: Page, q: string, texts: string[]) {
  await page.goto(searchUrl(q, 'posts'))
  await expect(page.getByRole('heading', { name: `Kết quả cho “${q}”` })).toBeVisible()
  if (!texts.length) await expect(page.getByText('Không tìm thấy bài viết')).toBeVisible()
  await expect(results(page)).toHaveCount(texts.length)
  for (const text of texts) await expect(results(page).filter({ hasText: text })).toHaveCount(1)
}

async function noPerson(page: Page, q: string) {
  await page.goto(searchUrl(q, 'people'))
  await expect(page.getByText('Không tìm thấy ai')).toBeVisible()
}

/** Gõ rồi Enter, và chờ lịch sử ghi xong để thứ tự không tuỳ mạng. */
async function searchFor(page: Page, word: string) {
  await box(page).fill(word)
  await Promise.all([
    page.waitForResponse(
      (it) => it.url().endsWith('/api/users/me/searches') && it.request().method() === 'POST',
    ),
    box(page).press('Enter'),
  ])
}

/** Mở lịch sử và chờ máy chủ trả lời: danh sách chưa tải cũng hiện câu "chưa có gì". */
async function openHistory(page: Page) {
  await Promise.all([
    page.waitForResponse(
      (it) => it.url().endsWith('/api/users/me/searches') && it.request().method() === 'GET',
    ),
    box(page).fill(''),
  ])
  await box(page).click()
}

/** Các từ trong lịch sử, từ trên xuống. */
const remembered = (page: Page, words: string[]) =>
  expect
    .poll(() =>
      history(page)
        .getByRole('button')
        .evaluateAll((all) => all.map((it) => it.getAttribute('aria-label'))),
    )
    .toEqual(words.map((it) => `Xoá ${it}`))

test('TC-020 tìm bài và người theo quyền xem, chặn, lịch sử trên hai máy', async ({ browser }) => {
  test.setTimeout(300_000)
  const m = Date.now()
  const word = `q${m}`
  const a = await newPerson(browser, `Tac${m}`)
  const b = await newPerson(browser, `Ban${m}`)
  const c = await newPerson(browser, 'La')
  const e = await newPerson(browser, `Chan${m}`)
  await befriend(a, b)
  const post = (who: Person, text: string, visibility = 'PUBLIC') =>
    publish(who.page, `Đà Lạt ${text}`, { visibility })
  await post(a, `${word} công khai`)
  await post(a, `${word} cho bạn`, 'FRIENDS')
  await post(a, `${word} riêng tư`, 'ONLY_ME')
  await post(a, `${word}hoa viết liền`)
  await post(b, `${word} của bạn`)
  await post(e, `${word} của người bị chặn`)

  const open = `${word} công khai`
  const friends = `${word} cho bạn`
  const own = `${word} riêng tư`
  const ofB = `${word} của bạn`
  const ofE = `${word} của người bị chặn`

  // Trước khi chặn: người lạ chỉ thấy bài công khai; chủ bài thấy đủ.
  await finds(a.page, word, [open, friends, own, ofB, ofE])
  await finds(b.page, word, [open, friends, ofB, ofE])
  await finds(c.page, word, [open, ofB, ofE])

  // Chặn rồi thì không bên nào tìm ra bài hay tên của bên kia.
  await b.page.goto(`/u/${e.username}`)
  await b.page.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
  await b.page.getByRole('button', { name: 'Chặn' }).click()
  await b.page.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(b.page.getByRole('heading', { name: 'Đã chặn (1)' })).toBeVisible()
  await finds(b.page, word, [open, friends, ofB])
  await finds(e.page, word, [open, ofE])
  await noPerson(b.page, `Chan${m}`)
  await noPerson(e.page, `Ban${m}`)
  await c.page.goto(searchUrl(`chan${m}`, 'people'))
  await expect(people(c.page).getByRole('link', { name: new RegExp(e.name) })).toBeVisible()

  // Không kể dấu và hoa thường; đủ mọi từ, không cần đứng cạnh nhau.
  for (const q of [
    `da lat ${word}`,
    `Đà Lạt ${word}`,
    `ĐÀ LẠT ${word.toUpperCase()}`,
    `${word} lat`,
  ]) {
    await finds(c.page, q, [open, ofB, ofE])
  }
  await finds(c.page, `${word} khongcotu`, [])

  // Tải lại và Back giữ đúng từ khoá, tab, kết quả.
  await finds(c.page, word, [open, ofB, ofE])
  await c.page.reload()
  await expect(results(c.page)).toHaveCount(3)
  await expect(tabLink(c.page, 'Bài viết')).toHaveAttribute('aria-current', 'page')
  await card(c.page, a.name, open).getByRole('link', { name: a.name }).click()
  await expect(c.page.getByRole('heading', { name: a.name })).toBeVisible()
  await c.page.goBack()
  await expect(c.page).toHaveURL(new RegExp(`/search#q=${word}&tab=posts$`))
  await expect(results(c.page)).toHaveCount(3)

  // Không có gì: nói rõ; mã HTML hiện như chữ; một ký tự thì nhắc gõ thêm.
  const odd = `<img src=x> ${m}khong`
  await c.page.goto(searchUrl(odd))
  await expect(c.page.getByRole('heading', { name: `Kết quả cho “${odd}”` })).toBeVisible()
  await expect(c.page.getByText('Không tìm thấy kết quả')).toBeVisible()
  await expect(people(c.page)).toHaveCount(0)
  await c.page.goto(searchUrl('a'))
  await expect(c.page.getByRole('main').getByText('Gõ ít nhất 2 ký tự để tìm.')).toBeVisible()

  // Lịch sử: mười từ gần nhất, chỉ ghi khi Enter.
  const d = await newPerson(browser, 'Su')
  const words = Array.from({ length: 11 }, (_, i) => `lichsu${i}`)
  for (const it of words) await searchFor(d.page, it)
  await box(d.page).fill('chigoma')
  let kept = [...words].reverse().slice(0, 10)
  await openHistory(d.page)
  await remembered(d.page, kept)
  // Tìm lại từ cũ: lên đầu, không thành hai dòng.
  await Promise.all([
    d.page.waitForResponse(
      (it) => it.url().endsWith('/api/users/me/searches') && it.request().method() === 'POST',
    ),
    history(d.page).getByText('lichsu1', { exact: true }).click(),
  ])
  await expect(d.page.getByRole('heading', { name: 'Kết quả cho “lichsu1”' })).toBeVisible()
  kept = ['lichsu1', ...kept.filter((it) => it !== 'lichsu1')]
  await openHistory(d.page)
  await remembered(d.page, kept)

  const second = await newTab(browser)
  await login(second, d.email)
  await openHistory(second)
  await remembered(second, kept)
  await second.getByRole('button', { name: 'Xoá lichsu5', exact: true }).click()
  kept = kept.filter((it) => it !== 'lichsu5')
  await remembered(second, kept)
  await d.page.reload()
  await openHistory(d.page)
  await remembered(d.page, kept)

  // Tài khoản khác không thấy.
  await c.page.goto('/')
  await openHistory(c.page)
  await expect(c.page.getByText('Gõ tên, từ khoá hoặc hashtag để tìm.')).toBeVisible()

  await d.page.getByRole('button', { name: 'Xoá tất cả' }).click()
  await expect(d.page.getByText('Gõ tên, từ khoá hoặc hashtag để tìm.')).toBeVisible()
  await second.reload()
  await openHistory(second)
  await expect(second.getByText('Gõ tên, từ khoá hoặc hashtag để tìm.')).toBeVisible()
})

test('TC-020 hashtag: gợi ý bằng bàn phím, các tab, thịnh hành, kiểm duyệt gỡ và cho hiện lại', async ({
  browser,
}) => {
  test.setTimeout(900_000)
  const m = Date.now()
  const hot = `nong${m}`
  const two = `hainguoi${m}`
  const secret = `kin${m}`
  const a = await newPerson(browser, `Nong${m}`)
  const b = await newPerson(browser, 'Binh')
  const c = await newPerson(browser, 'Chi')
  const d = await newPerson(browser, 'Dung')
  const mod = await newModerator(browser)
  await befriend(a, b)
  await befriend(a, d)

  // `hot`: ba người (An đăng hai bài và tự thích, Bình thích, Chi bình luận); bài Bạn bè của Dung
  // không tính. `two`: hai người, không được lên hộp. `secret`: chỉ có trong bài Bạn bè.
  const first = await publish(a.page, `biển đẹp #${hot}`)
  await publish(a.page, `lần nữa #${hot}`)
  await api(a.page, 'PUT', `/posts/${first}/reaction`, { kind: 'LIKE' })
  await api(b.page, 'PUT', `/posts/${first}/reaction`, { kind: 'LIKE' })
  await api(c.page, 'POST', `/posts/${first}/comments`, {
    clientCommentId: crypto.randomUUID(),
    text: 'đẹp',
  })
  await publish(d.page, `chỉ bạn bè #${hot}`, { visibility: 'FRIENDS' })
  const pair = await publish(a.page, `chỉ hai người #${two}`)
  await api(b.page, 'PUT', `/posts/${pair}/reaction`, { kind: 'LIKE' })
  await publish(a.page, `giữ kín #${secret}`, { visibility: 'FRIENDS' })

  // Chờ lượt đếm hashtag.
  const hotRow = tagList(c.page).getByRole('link', { name: new RegExp(`#${hot}`) })
  await c.page.goto(searchUrl(hot, 'tags'))
  await expect(async () => {
    await c.page.reload()
    await expect(hotRow).toContainText('3 người đang nói tới', { timeout: 3_000 })
  }).toPass({ timeout: 360_000, intervals: [10_000] })

  // Gợi ý chỉ bằng bàn phím: người trước, hashtag sau; không kể hoa thường.
  await c.page.goto('/')
  await box(c.page).focus()
  await c.page.keyboard.type(hot.toUpperCase())
  const list = c.page.getByRole('listbox', { name: 'Gợi ý' })
  const options = list.getByRole('option')
  await expect(options).toHaveCount(2)
  await expect(options.nth(0)).toContainText(a.name)
  await expect(options.nth(1)).toContainText(`#${hot}`)
  await c.page.keyboard.press('ArrowDown')
  await expect(options.nth(0)).toHaveAttribute('aria-selected', 'true')
  await c.page.keyboard.press('ArrowDown')
  await expect(options.nth(1)).toHaveAttribute('aria-selected', 'true')
  await c.page.keyboard.press('ArrowUp')
  await expect(options.nth(0)).toHaveAttribute('aria-selected', 'true')
  await c.page.keyboard.press('Escape')
  await expect(list).toHaveCount(0)
  await expect(box(c.page)).toBeFocused()
  await expect(box(c.page)).toHaveValue(hot.toUpperCase())
  await c.page.keyboard.press('ArrowDown')
  await expect(options).toHaveCount(2)
  await c.page.keyboard.press('ArrowDown')
  await c.page.keyboard.press('ArrowDown')
  await c.page.keyboard.press('Enter')
  await expect(c.page).toHaveURL(new RegExp(`/hashtag/${hot}$`))

  // Enter không chọn gợi ý: tab Tất cả, người, hashtag, rồi bài.
  await box(c.page).fill(hot)
  await box(c.page).press('Enter')
  await expect(tabLink(c.page, 'Tất cả')).toHaveAttribute('aria-current', 'page')
  await expect(people(c.page).getByRole('link', { name: new RegExp(a.name) })).toBeVisible()
  await expect(hotRow).toBeVisible()
  const posts = c.page.getByRole('region', { name: 'Bài viết' })
  await expect(posts.getByRole('article', { name: /^Bài viết của / })).toHaveCount(2)
  const tops = []
  for (const section of [people(c.page), tagList(c.page), posts]) {
    tops.push((await section.boundingBox())!.y)
  }
  expect(tops, 'thứ tự người, hashtag, bài viết').toEqual([...tops].sort((x, y) => x - y))
  await tabLink(c.page, 'Mọi người').click()
  await expect(people(c.page)).toBeVisible()
  await expect(tagList(c.page)).toHaveCount(0)
  await c.page.goBack()
  await expect(tabLink(c.page, 'Tất cả')).toHaveAttribute('aria-current', 'page')

  // Dấu # mở sẵn tab Hashtag.
  await box(c.page).fill(`#${hot}`)
  await box(c.page).press('Enter')
  await expect(tabLink(c.page, 'Hashtag')).toHaveAttribute('aria-current', 'page')
  await expect(hotRow).toBeVisible()

  // Trang tìm có đúng một ô, con trỏ nằm sẵn; gõ ở tab nào thì ở lại tab đó.
  await c.page.goto('/search#tab=people')
  await expect(c.page.getByText('Bạn muốn tìm ai?')).toBeVisible()
  await expect(c.page.getByRole('main').getByRole('combobox')).toBeFocused()
  await expect(box(c.page)).toHaveCount(1)
  await c.page.keyboard.type(hot)
  await c.page.getByRole('button', { name: 'Tìm', exact: true }).click()
  await expect(tabLink(c.page, 'Mọi người')).toHaveAttribute('aria-current', 'page')
  await expect(people(c.page).getByRole('link', { name: new RegExp(a.name) })).toBeVisible()

  // Thẻ chỉ có trong bài Bạn bè không lộ, kể cả với bạn (N20).
  for (const page of [c.page, b.page]) {
    await page.goto(searchUrl(secret, 'tags'))
    await expect(page.getByText('Không tìm thấy hashtag')).toBeVisible()
  }

  // Hộp thịnh hành: đúng số người; thẻ hai người không lên.
  const inBox = trending(c.page).getByRole('link', { name: new RegExp(`#${hot}`) })
  await c.page.goto('/')
  await expect(inBox).toContainText('3 người đang nói tới')
  await expect(trending(c.page).getByRole('link', { name: new RegExp(two) })).toHaveCount(0)
  expect(await trending(c.page).getByRole('link').count()).toBeLessThanOrEqual(5)
  await inBox.click()
  await expect(c.page).toHaveURL(new RegExp(`/hashtag/${hot}$`))
  await expect(results(c.page)).toHaveCount(2)
  await expect(c.page.getByRole('button', { name: 'Gỡ khỏi thịnh hành' })).toHaveCount(0)

  // Màn hẹp: hộp nằm trong trang tìm khi chưa gõ gì.
  const wide = c.page.viewportSize()!
  await c.page.setViewportSize({ width: 390, height: 844 })
  await c.page.goto('/search')
  await expect(inBox).toBeVisible()
  await c.page.setViewportSize(wide)

  /** Mở lại trang chủ; trả các thẻ máy chủ đưa cho hộp thịnh hành. */
  const reloadHome = async () => {
    await c.page.goto('/friends')
    const [answer] = await Promise.all([
      c.page.waitForResponse('**/api/hashtags/trending'),
      c.page.goto('/'),
    ])
    await expect(results(c.page).first()).toBeVisible()
    return ((await answer.json()) as { items: { tag: string }[] }).items.map((it) => it.tag)
  }

  // Gỡ: lần tải kế tiếp mất khỏi hộp và gợi ý; trang hashtag vẫn còn bài.
  await mod.goto(`/hashtag/${hot}`)
  await mod.getByRole('button', { name: 'Gỡ khỏi thịnh hành' }).click()
  await mod.getByRole('dialog').getByRole('button', { name: 'Gỡ', exact: true }).click()
  await expect(mod.getByRole('button', { name: 'Cho hiện lại' })).toBeVisible()
  expect(await reloadHome()).not.toContain(hot)
  await expect(inBox).toHaveCount(0)
  await c.page.goto(searchUrl(hot, 'tags'))
  await expect(c.page.getByText('Không tìm thấy hashtag')).toBeVisible()
  await c.page.goto(`/hashtag/${hot}`)
  await expect(results(c.page)).toHaveCount(2)

  await mod.getByRole('button', { name: 'Cho hiện lại' }).click()
  await mod.getByRole('dialog').getByRole('button', { name: 'Cho hiện', exact: true }).click()
  await expect(mod.getByRole('button', { name: 'Gỡ khỏi thịnh hành' })).toBeVisible()
  expect(await reloadHome()).toContain(hot)
  await expect(inBox).toBeVisible()
  await c.page.goto(searchUrl(hot, 'tags'))
  await expect(hotRow).toBeVisible()
})
