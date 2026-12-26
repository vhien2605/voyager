import { execFileSync } from 'node:child_process'
import { expect, test, type Page } from '@playwright/test'
import { numbered } from './pictures'
import { login } from './people'
import {
  api,
  befriend,
  bell,
  card,
  gone,
  lines,
  LIVE,
  newPerson,
  newTab,
  opener,
  publish,
} from './posts'

/** Cần cả stack. Test tắt recommend-service cần thêm DOWN_RECOMMEND_SERVICE và
 *  UP_RECOMMEND_SERVICE: lệnh bash tắt, bật service; lệnh bật phải trả về ngay. */

const composer = (page: Page) => page.getByRole('dialog', { name: 'Tạo bài viết' })
const editor = (page: Page) => page.getByRole('dialog', { name: 'Sửa bài viết' })
async function found(page: Page, q: string) {
  await page.goto(`/search#${new URLSearchParams({ q, tab: 'posts' })}`)
  await expect(page.getByRole('heading', { name: `Kết quả cho “${q}”` })).toBeVisible()
}
const results = (page: Page) => page.getByRole('article', { name: /^Bài viết của / })
const nothing = (page: Page) => page.getByText('Không tìm thấy bài viết')
const address = async (page: Page, author: string, text: string) =>
  (await card(page, author, text).locator('header a[href^="/posts/"]').getAttribute('href'))!

async function menu(page: Page, author: string, text: string, item: string) {
  const post = card(page, author, text)
  await post.getByRole('button', { name: 'Tuỳ chọn bài viết' }).click()
  await post.getByRole('button', { name: item }).click()
}

/** Giữ các lần đọc lại một bài, để nhãn đang chờ đứng yên tới khi gọi hàm trả về. */
async function holdReads(page: Page) {
  let release!: () => void
  const held = new Promise<void>((done) => (release = done))
  const read = (url: URL) => /^\/api\/posts\/[0-9a-f-]{36}$/.test(url.pathname)
  await page.route(read, async (route) => {
    if (route.request().method() === 'GET') await held
    await route.continue()
  })
  return async () => {
    release()
    await page.unroute(read)
  }
}

const notReloaded = async (page: Page) =>
  expect(await page.evaluate(() => 'notReloaded' in window), 'trang bị tải lại').toBe(true)
const markPage = (page: Page) => page.evaluate(() => Object.assign(window, { notReloaded: true }))

test('TC-020 đăng, chia sẻ, sửa, xoá: nhãn tự mất và tìm thấy ngay', async ({ browser }) => {
  test.setTimeout(240_000)
  const m = Date.now()
  const a = await newPerson(browser, 'An')
  const b = await newPerson(browser, 'Binh')
  await befriend(a, b)
  const old = `cu${m}`
  const fresh = `moi${m}`
  const said = `loi${m}`
  const mark = `chuyen${m}`

  // Đăng: người đăng thấy ngay kèm nhãn, nhãn tự mất.
  await a.page.goto('/')
  await markPage(a.page)
  let release = await holdReads(a.page)
  await opener(a.page).click()
  await composer(a.page).getByRole('textbox', { name: 'Nội dung bài viết' }).fill(`${mark} ${old}`)
  await composer(a.page).getByRole('button', { name: 'Đăng', exact: true }).click()
  const mine = card(a.page, a.name, mark)
  await expect(mine.getByText('Đang đăng')).toBeVisible()
  await expect(mine.getByText('Mọi người thấy bài sau khi đăng xong.')).toBeVisible()
  await expect(mine.getByRole('button', { name: 'Bình luận', exact: true })).toHaveCount(0)
  await release()
  await expect(mine.getByText('Đang đăng')).toHaveCount(0, LIVE)
  await expect(mine.getByRole('button', { name: 'Bình luận', exact: true })).toBeVisible()
  await notReloaded(a.page)

  // Người khác: lần tải kế tiếp thấy bài, và tìm thấy ngay.
  await b.page.goto('/')
  await expect(card(b.page, a.name, mark)).toBeVisible()
  await found(b.page, old)
  await expect(results(b.page)).toHaveCount(1)

  // Chia sẻ lên trang của mình; bài chia sẻ tìm theo lời viết của người chia sẻ (N19).
  const shared = card(b.page, a.name, mark)
  await shared.getByRole('button', { name: 'Chia sẻ', exact: true }).click()
  await b.page.getByRole('button', { name: 'Chia sẻ lên trang của bạn' }).click()
  const share = b.page.getByRole('dialog', { name: 'Chia sẻ bài viết' })
  await share.getByRole('textbox', { name: 'Nội dung bài viết' }).fill(said)
  await share.getByRole('button', { name: 'Đăng', exact: true }).click()
  await expect(b.page.getByText('Bài chia sẻ đang được đăng.')).toBeVisible()
  await b.page.goto(`/u/${b.username}`)
  const onProfile = card(b.page, b.name, said)
  await expect(onProfile).toContainText(mark)
  await expect(onProfile.getByText('Đang đăng')).toHaveCount(0, LIVE)
  await a.page.goto(`/u/${b.username}`)
  await expect(card(a.page, b.name, said)).toContainText(mark)
  await found(a.page, said)
  await expect(results(a.page)).toHaveCount(1)
  await found(a.page, old)
  await expect(results(a.page)).toHaveCount(1)
  await expect(card(a.page, a.name, mark)).toBeVisible()

  // Sửa chữ: "Đang lưu" rồi "Đã chỉnh sửa"; từ mới tìm ra, từ đã bỏ thì không.
  await a.page.goto(`/u/${a.username}`)
  await markPage(a.page)
  release = await holdReads(a.page)
  await menu(a.page, a.name, mark, 'Sửa bài viết')
  await editor(a.page).getByRole('textbox', { name: 'Nội dung bài viết' }).fill(`${mark} ${fresh}`)
  await editor(a.page).getByRole('button', { name: 'Lưu', exact: true }).click()
  const edited = card(a.page, a.name, fresh)
  await expect(edited.getByText('Đang lưu')).toBeVisible()
  await release()
  await expect(edited.getByText('Đang lưu')).toHaveCount(0, LIVE)
  await expect(edited.getByText('Đã chỉnh sửa')).toBeVisible()
  await notReloaded(a.page)
  await b.page.goto(`/u/${a.username}`)
  await expect(card(b.page, a.name, fresh).getByText('Đã chỉnh sửa')).toBeVisible()
  await expect(card(b.page, a.name, old)).toHaveCount(0)
  await found(b.page, fresh)
  await expect(results(b.page)).toHaveCount(1)
  await found(b.page, old)
  await expect(nothing(b.page)).toBeVisible()

  // Xoá: hết ngay ở mọi nơi.
  await menu(a.page, a.name, fresh, 'Xoá bài viết')
  await a.page
    .getByRole('dialog', { name: 'Xoá bài viết?' })
    .getByRole('button', { name: 'Xoá', exact: true })
    .click()
  await expect(card(a.page, a.name, fresh)).toHaveCount(0)
  await found(b.page, fresh)
  // Về lại địa chỉ đã mở thì trang hiện danh sách còn nhớ; tải lại mới là một lượt tìm mới.
  await b.page.reload()
  await expect(nothing(b.page)).toBeVisible()
})

test('TC-020 recommend-service ngừng: huỷ, giữ nội dung, đăng lại đúng một bài', async ({
  browser,
}) => {
  const down = process.env.DOWN_RECOMMEND_SERVICE
  const up = process.env.UP_RECOMMEND_SERVICE
  test.skip(!down || !up, 'đặt DOWN_RECOMMEND_SERVICE và UP_RECOMMEND_SERVICE để tắt, bật service')
  test.setTimeout(420_000)
  const run = (command: string) => execFileSync('bash', ['-c', command], { stdio: 'inherit' })
  const m = Date.now()
  const a = await newPerson(browser, 'An')
  const b = await newPerson(browser, `Binh${m}`)
  const c = await newPerson(browser, 'Chi')
  await befriend(a, b)
  const mark = `ngung${m}`
  const dropped = `bodi${m}`
  const stable = `ondinh${m}`
  const changed = `sua${m}`
  const stableId = await publish(a.page, `${stable} bản đầu`)
  const mentioned = () => lines(b.page).filter({ hasText: 'đã nhắc đến bạn trong một bài viết.' })
  const unmentioned = async () => {
    await b.page.goto('/friends')
    await bell(b.page).click()
    // Danh sách đã tải xong rồi mới kết luận là không có dòng nhắc tên.
    await expect(lines(b.page).first()).toBeVisible()
    await expect(mentioned()).toHaveCount(0)
  }
  let cancelled = ''
  let downed = false

  try {
    run(down!)
    downed = true
    await a.page.goto('/')
    await opener(a.page).click()
    const box = composer(a.page)
    await box.locator('input[type="file"]').setInputFiles(await numbered(a.page, 1))
    const text = box.getByRole('textbox', { name: 'Nội dung bài viết' })
    await text.fill(`${mark} cùng `)
    await text.press('Control+End')
    await text.pressSequentially(`@${b.name.split(' ')[0]}`)
    await a.page.getByRole('option', { name: new RegExp(b.name) }).click()
    await box.getByRole('button', { name: 'Đăng', exact: true }).click()
    await expect(box).toHaveCount(0, { timeout: 60_000 })
    const mine = card(a.page, a.name, mark)
    await expect(mine.getByText('Đang đăng')).toBeVisible()
    cancelled = await address(a.page, a.name, mark)
    await api(a.page, 'POST', '/posts', {
      clientPostId: crypto.randomUUID(),
      text: dropped,
      visibility: 'PUBLIC',
    })

    // Sửa một bài đang hiện trong lúc đó, rồi thu hẹp: chữ còn chờ, mức xem hẹp lại ngay (N31).
    const second = await a.page.context().newPage()
    await second.goto(`/posts/${stableId}`)
    await menu(second, a.name, stable, 'Sửa bài viết')
    await editor(second)
      .getByRole('textbox', { name: 'Nội dung bài viết' })
      .fill(`${stable} ${changed}`)
    await editor(second).getByRole('button', { name: 'Lưu', exact: true }).click()
    await expect(card(second, a.name, changed).getByText('Đang lưu')).toBeVisible()
    await b.page.goto(`/posts/${stableId}`)
    await expect(card(b.page, a.name, 'bản đầu')).toBeVisible()
    await expect(card(b.page, a.name, changed)).toHaveCount(0)
    await menu(second, a.name, stable, 'Thu hẹp người xem')
    const narrow = second.getByRole('dialog', { name: 'Thu hẹp người xem' })
    await narrow.getByRole('radio', { name: /^Bạn bè/ }).check()
    await narrow.getByRole('button', { name: 'Thu hẹp', exact: true }).click()
    await expect(narrow).toHaveCount(0)
    await c.page.goto(`/posts/${stableId}`)
    await expect(gone(c.page)).toBeVisible()

    // Đang chờ: không ai khác thấy, người được nhắc chưa được báo.
    await b.page.goto(cancelled)
    await expect(gone(b.page)).toBeVisible()
    await unmentioned()

    // Quá 20 giây: huỷ, còn nguyên chữ và ảnh; nhãn tự đổi.
    await expect(mine.getByText('Chưa đăng được', { exact: true })).toBeVisible({ timeout: 45_000 })
    await expect(mine).toContainText(mark)
    await expect(mine.getByRole('button', { name: 'Xem ảnh', exact: true })).toBeVisible()
    await expect(mine.getByRole('button', { name: 'Đăng lại' })).toBeVisible()
    await expect(second.getByText(/^Chưa lưu được bản sửa/)).toBeVisible({ timeout: 45_000 })
    await b.page.goto(cancelled)
    await expect(gone(b.page)).toBeVisible()
    await unmentioned()
    await b.page.goto(`/posts/${stableId}`)
    const old = card(b.page, a.name, 'bản đầu')
    await expect(old).toBeVisible()
    await expect(old.getByText('Đã chỉnh sửa')).toHaveCount(0)
    await expect(old.getByText('Bạn bè', { exact: true })).toBeVisible()

    // Máy khác vẫn thấy thẻ chưa đăng được.
    const elsewhere = await newTab(browser)
    await login(elsewhere, a.email)
    await elsewhere.goto(cancelled)
    await expect(elsewhere.getByText(/^Bài này chưa đăng được/)).toBeVisible()
    await elsewhere.context().close()
    await second.close()
  } finally {
    if (downed) {
      run(up!)
      await expect(async () => {
        await api(a.page, 'POST', '/search/posts', { q: stable })
      }).toPass({ timeout: 180_000, intervals: [3_000] })
    }
  }

  // Đăng lại, bấm hai lần liền: đúng một bài, đúng một dòng chuông.
  await a.page.goto(cancelled)
  const again = card(a.page, a.name, mark)
  await again.getByRole('button', { name: 'Đăng lại' }).dblclick()
  await expect(again.getByRole('button', { name: 'Bình luận', exact: true })).toBeVisible(LIVE)
  await b.page.goto(`/u/${a.username}`)
  await expect(card(b.page, a.name, mark)).toBeVisible()
  await expect(results(b.page).filter({ hasText: mark })).toHaveCount(1)
  await found(b.page, mark)
  await expect(results(b.page)).toHaveCount(1)
  await bell(b.page).click()
  await expect(mentioned()).toHaveCount(1)

  // Bản sửa hỏng: thử lại thì người khác thấy bản mới, mức xem vẫn hẹp.
  await a.page.goto(`/posts/${stableId}`)
  await a.page.getByRole('button', { name: 'Thử lại' }).click()
  await expect(card(a.page, a.name, changed).getByText('Đã chỉnh sửa')).toBeVisible(LIVE)
  await expect(a.page.getByText('Đang lưu')).toHaveCount(0, LIVE)
  await b.page.goto(`/posts/${stableId}`)
  await expect(card(b.page, a.name, changed)).toBeVisible()
  await c.page.reload()
  await expect(gone(c.page)).toBeVisible()

  // Bỏ bài bị huỷ: mất hẳn.
  await a.page.goto(`/u/${a.username}`)
  const unwanted = card(a.page, a.name, dropped)
  await unwanted.getByRole('button', { name: 'Bỏ', exact: true }).click()
  await a.page
    .getByRole('dialog', { name: 'Bỏ bài chưa đăng được?' })
    .getByRole('button', { name: 'Bỏ bài', exact: true })
    .click()
  await expect(unwanted).toHaveCount(0)
  await a.page.reload()
  await expect(card(a.page, a.name, mark)).toBeVisible()
  await expect(card(a.page, a.name, dropped)).toHaveCount(0)
})
