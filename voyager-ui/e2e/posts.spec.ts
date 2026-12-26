import { readFileSync } from 'node:fs'
import { expect, test, type Locator, type Page } from '@playwright/test'
import { numbered } from './pictures'
import {
  api,
  befriend,
  bell,
  card,
  gone,
  lines,
  LIVE,
  live,
  myId,
  newModerator,
  newPerson,
  newTab,
  opener,
  sideways,
} from './posts'
import { login } from './people'
import { clip, moving, playButton } from './videos'

/** Cần cả stack. Test nào cần Moderator thì cần thêm KEYCLOAK_ADMIN_PASSWORD (infra/.env). */

const commentDialog = (page: Page, author: string) =>
  page.getByRole('dialog', { name: `Bài viết của ${author}` })
const comment = (scope: Page | Locator, author: string, text: string) =>
  scope
    .getByRole('article', { name: `Bình luận của ${author}`, exact: true })
    .filter({ hasText: text })

async function writePost(page: Page, text: string, files: Parameters<Locator['setInputFiles']>[0]) {
  await opener(page).click()
  const box = page.getByRole('dialog', { name: 'Tạo bài viết' })
  await box.locator('input[type="file"]').setInputFiles(files)
  await box.getByRole('textbox', { name: 'Nội dung bài viết' }).fill(text)
  await box.getByRole('button', { name: 'Đăng', exact: true }).click()
  await expect(box).toHaveCount(0, { timeout: 60_000 })
}

async function openLine(page: Page, sentence: string) {
  await bell(page).click()
  await lines(page).getByRole('link').filter({ hasText: sentence }).first().click()
}

/** Không có nút của chức năng chưa làm (FR-025). */
const noUnbuilt = (scope: Page | Locator) =>
  expect(scope.getByRole('button', { name: /lưu bài|báo cáo|ghim|địa điểm|vị trí/i })).toHaveCount(
    0,
  )

async function menu(post: Locator, item: string) {
  await post.getByRole('button', { name: 'Tuỳ chọn bài viết' }).click()
  await post.getByRole('button', { name: item }).click()
}

test('TC-031 luồng chính: đăng, cảm xúc, bình luận, chia sẻ, chuông, sửa, thu hẹp, gỡ, xoá', async ({
  browser,
}) => {
  test.setTimeout(300_000)
  const a = await newPerson(browser, 'An')
  const b = await newPerson(browser, 'Binh')
  const c = await newPerson(browser, 'Chi')
  const mod = await newModerator(browser)
  await befriend(a, b)
  const mark = `Đà Nẵng ${Date.now()}`
  const tag = `chuyen${Date.now()}`
  await a.page.goto('/')
  await b.page.goto('/')

  // A đăng: chữ, 2 ảnh, 1 video, hashtag, nhắc B.
  await opener(a.page).click()
  const composer = a.page.getByRole('dialog', { name: 'Tạo bài viết' })
  await noUnbuilt(composer)
  const video = { name: 'canh.mp4', mimeType: 'video/mp4', buffer: readFileSync(clip(3, 640, 360)) }
  await composer
    .locator('input[type="file"]')
    .setInputFiles([...(await numbered(a.page, 2)), video])
  const text = composer.getByRole('textbox', { name: 'Nội dung bài viết' })
  await text.fill(`${mark} #${tag} cùng `)
  await text.press('Control+End')
  await text.pressSequentially('@Binh')
  await a.page.getByRole('option', { name: new RegExp(b.name) }).click()
  await composer.getByRole('button', { name: 'Đăng', exact: true }).click()
  await expect(composer).toHaveCount(0, { timeout: 60_000 })
  const mine = card(a.page, a.name, mark)
  await expect(mine.getByRole('link', { name: b.name })).toBeVisible()
  // N28: người khác chỉ thấy bài và được báo sau khi nhãn mất.
  await expect(mine.getByText('Đang đăng')).toHaveCount(0, LIVE)
  const address = (await mine.locator(`header a[href^="/posts/"]`).getAttribute('href'))!
  await noUnbuilt(mine)
  await mine.getByRole('button', { name: 'Tuỳ chọn bài viết' }).click()
  await noUnbuilt(mine)
  await expect(mine.getByRole('button', { name: 'Lưu', exact: true })).toHaveCount(0)
  await a.page.keyboard.press('Escape')

  // B được báo nhắc tên khi trang đang mở sẵn.
  await bell(b.page).click()
  await expect(
    lines(b.page).filter({ hasText: 'đã nhắc đến bạn trong một bài viết.' }),
  ).toHaveCount(1)
  await b.page.keyboard.press('Escape')

  // Video xử lý xong thì thẻ của A tự đổi.
  const cell = /^Xem video 3 trên 3/
  await expect(mine.getByRole('button', { name: cell })).toBeVisible({ timeout: 90_000 })
  await b.page.reload()
  const seen = card(b.page, a.name, mark)
  await expect(seen.getByRole('button', { name: cell })).toBeVisible()
  await expect(seen.getByRole('button', { name: 'Xem ảnh 1 trên 3' })).toBeVisible()
  await expect(seen.getByRole('link', { name: `#${tag}` })).toBeVisible()

  // Yêu thích; A đang mở app được báo và bấm vào tới đúng bài.
  const like = seen.locator('button[aria-keyshortcuts="ArrowUp"]')
  await like.hover()
  await seen.getByRole('button', { name: 'Yêu thích', exact: true }).click()
  await expect(like).toHaveText(/Yêu thích/)
  await expect(bell(a.page)).toHaveAccessibleName('Thông báo, 2 chưa đọc') // lời chấp nhận kết bạn
  await openLine(a.page, `${b.name} đã bày tỏ cảm xúc về bài viết của bạn.`)
  await expect(a.page).toHaveURL(new RegExp(`${address}$`))
  await expect(card(a.page, a.name, mark)).toBeVisible()

  // Hộp bình luận: viết, trả lời kèm ảnh, đóng thì bảng tin ở đúng chỗ.
  await b.page.setViewportSize({ width: 1280, height: 600 })
  const open = seen.getByRole('button', { name: 'Bình luận', exact: true })
  await open.evaluate((it) => it.scrollIntoView({ block: 'center' }))
  const scrolled = await b.page.evaluate(() => scrollY)
  expect(scrolled, 'bảng tin chưa cuộn thì không kiểm được chỗ cũ').toBeGreaterThan(0)
  await open.click()
  const box = commentDialog(b.page, a.name)
  await noUnbuilt(box)
  await box.getByRole('textbox', { name: 'Viết bình luận' }).fill('đẹp quá')
  await box.getByRole('textbox', { name: 'Viết bình luận' }).press('Enter')
  const first = comment(box, b.name, 'đẹp quá')
  await expect(first).toBeVisible()
  await first.getByRole('button', { name: 'Trả lời', exact: true }).click()
  // SAU KHI GHÉP (brief 003): nút "Thêm ảnh" của ô bình luận.
  const chooser = b.page.waitForEvent('filechooser')
  await box.getByRole('button', { name: 'Thêm ảnh' }).click()
  await (await chooser).setFiles(await numbered(b.page, 1))
  await box.getByRole('textbox', { name: 'Viết câu trả lời' }).fill('đi lần nữa nhé')
  await box.getByRole('button', { name: 'Gửi bình luận' }).click()
  const reply = comment(box, b.name, 'đi lần nữa nhé')
  await expect(reply).toBeVisible({ timeout: 30_000 })
  await expect(reply.getByRole('button', { name: /^Xem ảnh/ })).toBeVisible({ timeout: 30_000 })
  await box.getByRole('button', { name: 'Đóng', exact: true }).click()
  await expect(box).toHaveCount(0)
  expect(
    Math.abs((await b.page.evaluate(() => scrollY)) - scrolled),
    'bảng tin bị dịch',
  ).toBeLessThan(2)
  await expect(seen.getByRole('button', { name: '2 bình luận' })).toBeVisible()

  // Chia sẻ lên trang và vào chat với A.
  await seen.getByRole('button', { name: 'Chia sẻ', exact: true }).click()
  await b.page.getByRole('button', { name: 'Chia sẻ lên trang của bạn' }).click()
  const share = b.page.getByRole('dialog', { name: 'Chia sẻ bài viết' })
  await share.getByRole('button', { name: 'Đăng', exact: true }).click()
  await expect(b.page.getByText('Bài chia sẻ đang được đăng.')).toBeVisible()
  await seen.getByRole('button', { name: 'Chia sẻ', exact: true }).click()
  await b.page.getByRole('button', { name: 'Gửi trong tin nhắn' }).click()
  const send = b.page.getByRole('dialog', { name: 'Gửi trong tin nhắn' })
  await send.getByRole('button', { name: `Gửi ${a.name}`, exact: true }).click()
  await expect(send.getByText('Đã gửi', { exact: true })).toBeVisible()
  await send.getByRole('button', { name: 'Xong' }).click()

  // Dòng bình luận: tới đúng bình luận mới nhất và làm nổi nó.
  await openLine(a.page, `${b.name} đã bình luận về bài viết của bạn.`)
  await expect(a.page).toHaveURL(new RegExp(`${address}\\?comment=`))
  await expect(a.page.locator('article[data-highlighted="true"]')).toContainText('đi lần nữa nhé')
  // Thẻ trong chat mở đúng bài.
  await a.page.getByRole('link', { name: 'Tin nhắn, 1 cuộc chưa đọc' }).click()
  await a.page
    .getByRole('navigation', { name: 'Danh sách tin nhắn' })
    .getByRole('link', { name: new RegExp(b.name) })
    .click()
  await a.page
    .getByRole('region', { name: 'Nội dung cuộc trò chuyện' })
    .getByRole('link')
    .filter({ hasText: mark })
    .click()
  await expect(a.page).toHaveURL(new RegExp(`${address}$`))

  // C mở link: Công khai thì thấy; chưa đăng nhập thì đăng nhập xong tới đúng bài.
  await c.page.goto(address)
  await expect(card(c.page, a.name, mark)).toBeVisible()
  const guest = await newTab(browser)
  await guest.goto(address)
  await guest.locator('#username').fill(c.email)
  await guest.locator('#password').fill('matkhau8')
  await guest.locator('[type=submit]').click()
  await expect(guest).toHaveURL(new RegExp(`${address}$`))
  await expect(card(guest, a.name, mark)).toBeVisible()
  await guest.context().close()

  // Moderator gỡ câu trả lời; B được báo, không nêu ai gỡ.
  await mod.goto(address)
  const thread = mod.getByRole('region', { name: 'Bình luận' })
  await thread.getByRole('button', { name: 'Xem 1 câu trả lời' }).click()
  const bad = comment(thread, b.name, 'đi lần nữa nhé')
  await bad.getByRole('button', { name: 'Tuỳ chọn bình luận' }).click()
  // SAU KHI GHÉP (brief 006): mục "Gỡ vì vi phạm" và nút "Gỡ" của hộp hỏi lại.
  await bad.getByRole('button', { name: 'Gỡ vì vi phạm' }).click()
  await mod.getByRole('dialog').getByRole('button', { name: 'Gỡ', exact: true }).click()
  await expect(bad).toHaveCount(0)
  await bell(b.page).click()
  await expect(
    lines(b.page).filter({ hasText: /Bình luận bạn viết lúc .* đã bị gỡ vì vi phạm quy định\./ }),
  ).toHaveCount(1)
  await b.page.keyboard.press('Escape')

  // A sửa.
  const own = card(a.page, a.name, mark)
  await menu(own, 'Sửa bài viết')
  const edit = a.page.getByRole('dialog', { name: 'Sửa bài viết' })
  await edit.getByRole('textbox', { name: 'Nội dung bài viết' }).press('Control+End')
  await edit.getByRole('textbox', { name: 'Nội dung bài viết' }).pressSequentially(' (đã sửa)')
  await edit.getByRole('button', { name: 'Lưu', exact: true }).click()
  // N30: người khác thấy bản mới khi nhãn "Đang lưu" đã mất.
  await expect(edit).toHaveCount(0)
  await expect(own.getByText('Đang lưu')).toHaveCount(0, LIVE)
  await expect(own.getByText('Đã chỉnh sửa')).toBeVisible()
  await c.page.reload()
  await expect(card(c.page, a.name, mark)).toContainText('(đã sửa)')

  // Tắt bình luận.
  await menu(own, 'Tắt bình luận')
  await expect(a.page.getByText('Người đăng đã tắt bình luận')).toBeVisible()
  await c.page.reload()
  await expect(c.page.getByText('Người đăng đã tắt bình luận')).toBeVisible()
  await expect(c.page.getByRole('textbox', { name: 'Viết bình luận' })).toHaveCount(0)

  // Thu hẹp còn Bạn bè: C mất, B còn.
  await menu(own, 'Sửa bài viết')
  await edit.getByRole('button', { name: 'Người xem: Công khai' }).click()
  // Chọn xong danh sách đóng ngay, nên không dùng `check()`.
  await edit.getByRole('radio', { name: /^Bạn bè/ }).click()
  await edit.getByRole('button', { name: 'Lưu', exact: true }).click()
  await expect(edit).toHaveCount(0)
  await c.page.reload()
  await expect(gone(c.page)).toBeVisible()
  await b.page.goto(address)
  await expect(card(b.page, a.name, mark)).toBeVisible()

  // Xoá.
  await menu(own, 'Xoá bài viết')
  await a.page
    .getByRole('dialog', { name: 'Xoá bài viết?' })
    .getByRole('button', { name: 'Xoá', exact: true })
    .click()
  await expect(gone(a.page)).toBeVisible()
  for (const page of [b.page, c.page]) {
    await page.goto(address)
    await expect(gone(page)).toBeVisible()
  }
})

test('TC-026 dòng chuông của sáu loại tới trong 2 giây, gộp thì không báo lại', async ({
  browser,
}) => {
  test.setTimeout(240_000)
  const a = await newPerson(browser, 'An')
  const b = await newPerson(browser, 'Binh')
  const c = await newPerson(browser, 'Chi')
  const mod = await newModerator(browser)
  await befriend(a, b)
  const me = await myId(a.page)

  // Một tab của A giữ danh sách thông báo, một tab ở bảng tin để xem số ở chuông và thông báo ngắn.
  const list = a.page
  await list.goto('/notifications')
  const readAll = list.getByRole('button', { name: 'Đọc tất cả' })
  await readAll.click()
  await expect(readAll).toHaveCount(0)
  const home = await list.context().newPage()
  let frames = 0
  home.on('websocket', (socket) =>
    socket.on('framereceived', ({ payload }) => {
      if (String(payload).includes('notification.created')) frames++
    }),
  )
  await home.goto('/notifications')
  await home.getByRole('link', { name: 'Voyager' }).click()
  await expect(bell(home)).toHaveAccessibleName('Thông báo')
  const toast = home
    .getByRole('status')
    .filter({ has: home.getByRole('button', { name: 'Đóng thông báo' }) })

  const times: number[] = []
  let unread = 0
  /** `fresh`: việc này thêm một dòng; không thì gộp vào dòng đang có. */
  async function measured(fresh: boolean, sentence: RegExp, act: () => Promise<unknown>) {
    const before = frames
    await act()
    const from = Date.now()
    await lines(list).first().filter({ hasText: sentence }).waitFor({ timeout: 10_000 })
    times.push(Date.now() - from)
    await expect.poll(() => frames, { message: String(sentence) }).toBeGreaterThan(before)
    if (fresh) unread++
    await expect(bell(home)).toHaveAccessibleName(`Thông báo, ${unread} chưa đọc`)
    if (fresh) {
      await expect(toast).toContainText(sentence)
      await toast.getByRole('button', { name: 'Đóng thông báo' }).click()
    }
    await expect(toast).toHaveCount(0)
  }

  const names = `(${b.name} và ${c.name}|${c.name} và ${b.name})`
  const pair = (rest: string) => new RegExp(`${names} ${rest}`)
  const one = (rest: string) => new RegExp(`${b.name} ${rest}`)
  const send = (person: typeof a, path: string, text: string, more?: object) =>
    api(person.page, 'POST', path, { clientCommentId: crypto.randomUUID(), text, ...more })
  // N28: chờ bài hiện rồi mới bình luận được; dòng nhắc tên cũng tính giờ từ lúc bài hiện.
  const publish = async (person: typeof a, text: string, more?: object) => {
    const answer = await api(person.page, 'POST', '/posts', {
      clientPostId: crypto.randomUUID(),
      text,
      visibility: 'PUBLIC',
      ...more,
    })
    await live(person.page, answer.id)
    return answer
  }
  const react = (person: typeof a, path: string) => () =>
    api(person.page, 'PUT', `${path}/reaction`, { kind: 'LIKE' })

  const posts: string[] = []
  for (const round of [1, 2]) {
    const p = (await publish(a, `bài ${round}`)).id
    posts.push(p)
    const onMine = (await send(a, `/posts/${p}/comments`, 'bình luận của An')).id
    const q = (await publish(b, `bài của Bình ${round}`)).id
    const root = (await send(a, `/posts/${q}/comments`, 'hỏi')).id
    const doomed = (await send(a, `/posts/${q}/comments`, 'sẽ bị gỡ')).id

    let act = 'đã bày tỏ cảm xúc về bài viết của bạn'
    await measured(true, one(act), react(b, `/posts/${p}`))
    await measured(false, pair(act), react(c, `/posts/${p}`))
    act = 'đã bình luận về bài viết của bạn'
    await measured(true, one(act), () => send(b, `/posts/${p}/comments`, 'một'))
    await measured(false, pair(act), () => send(c, `/posts/${p}/comments`, 'hai'))
    act = 'đã bày tỏ cảm xúc về bình luận của bạn'
    await measured(true, one(act), react(b, `/comments/${onMine}`))
    await measured(false, pair(act), react(c, `/comments/${onMine}`))
    act = 'đã trả lời trong một cuộc bình luận bạn tham gia'
    const answer = { replyToId: root }
    await measured(true, one(act), () => send(b, `/posts/${q}/comments`, 'ba', answer))
    await measured(false, pair(act), () => send(c, `/posts/${q}/comments`, 'bốn', answer))
    await measured(true, one('đã nhắc đến bạn trong một bài viết'), () =>
      publish(b, '@[1] đi không', { mentions: [{ number: 1, userId: me }] }),
    )
    await measured(true, /Bình luận bạn viết lúc .* đã bị gỡ vì vi phạm quy định/, () =>
      api(mod, 'DELETE', `/moderation/comments/${doomed}`),
    )
  }

  const sorted = [...times].sort((x, y) => x - y)
  const p95 = sorted[Math.ceil(sorted.length * 0.95) - 1]
  console.log(`TC-026 ${times.length} lần: p95 ${p95} ms; ${sorted.join(', ')}`)
  expect(times).toHaveLength(20)
  expect(p95, 'p95 của chuông').toBeLessThanOrEqual(2_000)

  // Bài đã xoá: dòng còn, bấm vào thì báo không xem được.
  await api(a.page, 'DELETE', `/posts/${posts[1]}`)
  await lines(list)
    .getByRole('link')
    .filter({ hasText: 'đã bày tỏ cảm xúc về bài viết của bạn' })
    .first()
    .click()
  await expect(gone(list)).toBeVisible()
})

/** Bấm Tab (hay Shift+Tab) tới khi tiêu điểm đứng đúng chỗ: chỗ đó tới được bằng bàn phím. */
async function tabTo(page: Page, target: Locator, key = 'Tab') {
  await expect(target).toBeVisible()
  for (let i = 0; i < 80; i++) {
    if (await target.evaluate((it) => it === document.activeElement)) return
    await page.keyboard.press(key)
  }
  await expect(target, `không tới được bằng ${key}`).toBeFocused()
}

test('TC-032 trang chưa có gì; chỉ bằng bàn phím; chạm và giữ trên màn cảm ứng', async ({
  browser,
}) => {
  test.setTimeout(180_000)
  const d = await newPerson(browser, 'Dung')
  const page = d.page

  // Trang chưa có gì vẫn nói được việc làm tiếp theo.
  await page.goto('/')
  await expect(page.getByText('Bạn chưa có bạn bè')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Tìm bạn bè' })).toBeVisible()
  await page.goto(`/u/${d.username}`)
  await expect(page.getByText('Chưa có bài viết nào để hiện.')).toBeVisible()
  await expect(opener(page)).toBeVisible()
  const unused = `chuaai${Date.now()}`
  await page.goto(`/hashtag/${unused}`)
  await expect(page.getByText('Chưa có bài nào để xem')).toBeVisible()
  await expect(page.getByText(`Viết một bài có #${unused}`)).toBeVisible()

  // Chỉ bàn phím: đăng.
  const mark = `bàn phím ${Date.now()}`
  await page.goto('/')
  await tabTo(page, opener(page))
  await page.keyboard.press('Enter')
  const composer = page.getByRole('dialog', { name: 'Tạo bài viết' })
  await expect(composer.getByRole('textbox', { name: 'Nội dung bài viết' })).toBeFocused()
  await page.keyboard.type(mark)
  await tabTo(page, composer.getByRole('button', { name: 'Đăng', exact: true }))
  await page.keyboard.press('Enter')
  await expect(composer).toHaveCount(0)
  await expect(opener(page)).toBeFocused()

  // Cả sáu cảm xúc: mũi tên lên mở hàng ở cái đang chọn, mũi tên phải sang cái kế.
  const post = card(page, d.name, mark)
  await expect(post.getByText('Đang đăng')).toHaveCount(0, LIVE)
  const main = post.locator('button[aria-keyshortcuts="ArrowUp"]')
  await tabTo(page, main)
  const kinds = ['Thích', 'Yêu thích', 'Haha', 'Wow', 'Buồn', 'Phẫn nộ']
  for (const [i, name] of kinds.entries()) {
    await page.keyboard.press('ArrowUp')
    await expect(post.getByRole('group', { name: 'Chọn cảm xúc' })).toBeVisible()
    if (i) await page.keyboard.press('ArrowRight')
    await page.keyboard.press('Enter')
    await expect(main, name).toHaveText(new RegExp(`${name}$`))
    await expect(main).toBeFocused()
  }

  // Bình luận, trả lời, đóng: tiêu điểm về nút đã mở.
  const open = post.getByRole('button', { name: 'Bình luận', exact: true })
  await tabTo(page, open)
  await page.keyboard.press('Enter')
  const box = commentDialog(page, d.name)
  await expect(box.getByRole('textbox', { name: 'Viết bình luận' })).toBeFocused()
  await page.keyboard.type('câu gốc')
  await page.keyboard.press('Enter')
  const root = comment(box, d.name, 'câu gốc')
  await expect(root).toBeVisible()
  await tabTo(page, root.getByRole('button', { name: 'Trả lời', exact: true }), 'Shift+Tab')
  await page.keyboard.press('Enter')
  await expect(box.getByRole('textbox', { name: 'Viết câu trả lời' })).toBeFocused()
  await page.keyboard.type('câu đáp')
  await page.keyboard.press('Enter')
  await expect(comment(box, d.name, 'câu đáp')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(box).toHaveCount(0)
  await expect(open).toBeFocused()

  // Màn cảm ứng rộng 390: đăng, giữ để chọn cảm xúc, bình luận.
  const context = await browser.newContext({ hasTouch: true, isMobile: true })
  const phone = await context.newPage()
  // Đăng nhập rồi mới thu hẹp: ở 390 chuông không còn là nút mà `login` chờ.
  await login(phone, d.email)
  await phone.setViewportSize({ width: 390, height: 844 })
  const tapped = `chạm ${Date.now()}`
  await opener(phone).tap()
  const sheet = phone.getByRole('dialog', { name: 'Tạo bài viết' })
  await sheet.getByRole('textbox', { name: 'Nội dung bài viết' }).fill(tapped)
  await sheet.getByRole('button', { name: 'Đăng', exact: true }).tap()
  await expect(sheet).toHaveCount(0)
  const touched = card(phone, d.name, tapped)
  await expect(touched.getByText('Đang đăng')).toHaveCount(0, LIVE)
  const like = touched.locator('button[aria-keyshortcuts="ArrowUp"]')
  await like.scrollIntoViewIfNeeded()
  const at = (await like.boundingBox())!
  const finger = await context.newCDPSession(phone)
  const row = touched.getByRole('group', { name: 'Chọn cảm xúc' })
  await finger.send('Input.dispatchTouchEvent', {
    type: 'touchStart',
    touchPoints: [{ x: at.x + at.width / 2, y: at.y + at.height / 2 }],
  })
  await expect(row).toBeVisible()
  await finger.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
  // Thả tay sau khi giữ không tính là bấm Thích.
  await expect(row).toBeVisible()
  await expect(like).toHaveAttribute('aria-pressed', 'false')
  await row.getByRole('button', { name: 'Haha', exact: true }).tap()
  await expect(like).toHaveText(/Haha$/)
  await touched.getByRole('button', { name: 'Bình luận', exact: true }).tap()
  const small = commentDialog(phone, d.name)
  await small.getByRole('textbox', { name: 'Viết bình luận' }).fill('gõ bằng tay')
  await small.getByRole('button', { name: 'Gửi bình luận' }).tap()
  await expect(comment(small, d.name, 'gõ bằng tay')).toBeVisible()
  expect(await sideways(phone), 'cuộn ngang ở 390').toBeLessThanOrEqual(0)
  await context.close()
})

test('TC-036 video 720p của bài: khung hình đầu và tua trong 2 giây', async ({ browser }) => {
  test.setTimeout(240_000)
  const { page, name } = await newPerson(browser, 'Phim')
  const mark = `phim ${Date.now()}`
  await page.goto('/')
  await writePost(page, mark, clip(20, 1280, 720))
  const post = card(page, name, mark)
  await expect(post.locator(playButton(page))).toBeVisible({ timeout: 150_000 })
  // Tải lại để trình duyệt chưa giữ gì của video.
  await page.reload()
  const player = post.locator('video')
  let from = Date.now()
  await post.locator(playButton(page)).click()
  await moving(player, 0.2)
  const start = Date.now() - from
  from = Date.now()
  const middle = await player.evaluate((it: HTMLVideoElement) => {
    it.currentTime = it.duration / 2
    return it.duration / 2
  })
  await moving(player, middle + 0.2)
  const jump = Date.now() - from
  console.log(`TC-036 video 720p của bài: phát ${start} ms, tua ${jump} ms`)
  expect(await player.evaluate((it: HTMLVideoElement) => it.videoHeight)).toBe(720)
  expect(start, 'khung hình đầu').toBeLessThanOrEqual(2000)
  expect(jump, 'tua').toBeLessThanOrEqual(2000)
})
