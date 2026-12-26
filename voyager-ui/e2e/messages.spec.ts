import { expect, test, type Browser, type Locator, type Page } from '@playwright/test'
import { invite, register } from './people'
import { loadedPictures, numbered, sendPictures } from './pictures'

const LOCKED = 'Bạn không thể gửi tin nhắn trong cuộc trò chuyện này.'

interface Person {
  page: Page
  name: string
  username: string
}

async function newPerson(page: Page, firstName: string): Promise<Person> {
  await register(page, firstName)
  const username = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  return { page, name: `${firstName} Nguyen`, username }
}

async function befriend(a: Person, b: Person) {
  await invite(a.page, b.username)
  await b.page.goto(`/u/${a.username}`)
  await b.page.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(b.page.getByRole('button', { name: 'Bạn bè', exact: true })).toBeVisible()
}

async function friends(page: Page, browser: Browser) {
  const a = await newPerson(page, 'An')
  const b = await newPerson(await (await browser.newContext()).newPage(), 'Binh')
  await befriend(a, b)
  return [a, b] as const
}

const composer = (page: Page) => page.getByRole('textbox', { name: 'Tin nhắn' })
const region = (page: Page) => page.getByRole('region', { name: 'Nội dung cuộc trò chuyện' })
const bubbles = (page: Page) => region(page).locator('[data-anchor]')
const list = (page: Page) => page.getByRole('navigation', { name: 'Danh sách tin nhắn' })
const row = (page: Page, name: string) => list(page).getByRole('link', { name: new RegExp(name) })
const tab = (page: Page) =>
  page.getByRole('navigation', { name: 'Chính' }).getByRole('link', { name: /^Tin nhắn/ })
const unreadTab = (page: Page, count: number) =>
  expect(tab(page)).toHaveAccessibleName(count ? `Tin nhắn, ${count} cuộc chưa đọc` : 'Tin nhắn')
const toast = (page: Page) => page.getByRole('link', { name: /^Tin mới từ/ })
/** Dòng tin (cả chữ, trạng thái, ảnh đã xem) có bong bóng đúng chữ đó. */
const line = (page: Page, text: string) =>
  region(page)
    .getByRole('listitem')
    .filter({ has: page.locator('[data-anchor]').getByText(text, { exact: true }) })
/** Mọi dòng đang có ảnh đã xem. */
const seenLines = (page: Page) =>
  region(page)
    .getByRole('listitem')
    .filter({ hasText: /Đã xem:/ })

/** Chromium không màn hình coi mọi trang là đang hiện: giả tab ẩn. */
async function setHidden(page: Page, hidden: boolean) {
  await page.evaluate((hidden) => {
    Object.defineProperty(document, 'visibilityState', {
      value: hidden ? 'hidden' : 'visible',
      configurable: true,
    })
    document.dispatchEvent(new Event('visibilitychange'))
  }, hidden)
}
const another = async (browser: Browser, firstName: string) =>
  newPerson(await (await browser.newContext()).newPage(), firstName)

/** Desktop Chrome rộng 1280px, hẹp hơn 85rem: công tắc nằm trong bảng phải mở bằng nút. */
async function muteSwitch(page: Page) {
  await page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' }).click()
  return page.getByRole('switch', { name: 'Tắt thông báo' })
}

async function write(page: Page, text: string) {
  await composer(page).fill(text)
  await composer(page).press('Enter')
}

async function chatFromProfile(me: Person, other: Person) {
  await me.page.goto(`/u/${other.username}`)
  await me.page.getByRole('button', { name: 'Nhắn tin' }).click()
  await expect(composer(me.page)).toBeFocused()
  return new URL(me.page.url()).pathname
}

async function chatFromFriends(me: Person, other: Person) {
  await me.page.goto('/friends/all')
  await me.page.getByRole('button', { name: `Nhắn tin ${other.name}` }).click()
  await expect(composer(me.page)).toBeVisible()
  return new URL(me.page.url()).pathname
}

/** Gửi thẳng qua API bằng phiên của tab, để tạo nhiều tin nhanh. */
async function post(page: Page, path: string, text: string) {
  const status = await page.evaluate(
    async ({ url, text }) => {
      const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
      const token = JSON.parse(sessionStorage.getItem(key)!).access_token
      const answer = await fetch(url, {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ clientMessageId: crypto.randomUUID(), text }),
      })
      return answer.status
    },
    { url: `/api/conversations/${path.split('/').pop()}/messages`, text },
  )
  expect(status, `gửi "${text}"`).toBe(201)
}

test('TC-001 mở từ hồ sơ và từ danh sách bạn, nhắn qua lại, tải lại vẫn đủ', async ({
  page,
  browser,
}) => {
  const [an, binh] = await friends(page, browser)

  const path = await chatFromProfile(an, binh)
  await expect(an.page.getByText('Hãy gửi lời chào đầu tiên.')).toBeVisible()
  await write(an.page, 'Chào Bình')
  await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)
  await composer(an.page).fill('Dòng một')
  await composer(an.page).press('Shift+Enter')
  await composer(an.page).pressSequentially('dòng hai')
  await composer(an.page).press('Enter')
  await expect(bubbles(an.page)).toHaveCount(2)

  expect(await chatFromFriends(binh, an), 'cùng một cuộc trò chuyện').toBe(path)
  await write(binh.page, 'Chào An 👋')
  await expect(bubbles(binh.page)).toHaveCount(3)
  // Một emoji mới của Unicode 17 là một tin bình thường.
  await write(binh.page, '\u{1FAEA}')
  await expect(bubbles(binh.page)).toHaveCount(4)
  await expect(binh.page.getByText('Đang gửi…')).toHaveCount(0)

  const all = ['Chào Bình', 'Dòng một\ndòng hai', 'Chào An 👋', '\u{1FAEA}']
  for (const { page: tab } of [an, binh]) {
    await tab.reload()
    await expect(bubbles(tab)).toHaveText(all, { useInnerText: true })
  }
})

test('TC-004 120 tin, kéo ngược tới đầu, đủ một lần và tin đang đọc không dịch', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  // Mỗi người đúng 60 tin, vừa bằng giới hạn một phút.
  const texts = Array.from({ length: 120 }, (_, i) => `tin số ${i + 1}`)
  for (const [i, text] of texts.entries()) await post(i % 2 ? binh.page : an.page, path, text)

  // Giữ trang cũ lại cho tới khi đo xong vị trí.
  let release: (() => void) | undefined
  await an.page.route(/\/messages\?before=/, async (route) => {
    await new Promise<void>((resolve) => (release = resolve))
    await route.continue()
  })
  await an.page.reload()
  await expect(bubbles(an.page)).toHaveCount(50)
  await expect(bubbles(an.page).last()).toBeInViewport()

  for (const [first, count] of [
    [71, 100],
    [21, 120],
  ]) {
    const asked = an.page.waitForRequest(/\/messages\?before=/)
    await region(an.page).evaluate((box) => (box.scrollTop = 0))
    await asked
    const reading = region(an.page).getByText(`tin số ${first}`, { exact: true })
    const before = (await reading.boundingBox())!.y
    await expect.poll(() => !!release).toBe(true)
    release!()
    release = undefined
    await expect(bubbles(an.page)).toHaveCount(count)
    const after = (await reading.boundingBox())!.y
    expect(Math.abs(after - before), `tin số ${first} bị dịch`).toBeLessThanOrEqual(2)
  }

  await expect(bubbles(an.page)).toHaveText(texts)
  await expect(an.page.getByText(/^Đầu cuộc trò chuyện với/)).toBeAttached()
  await expect(an.page.getByRole('button', { name: 'Tải tin cũ hơn' })).toHaveCount(0)
})

test('TC-041 gửi lại khi lỗi, bị huỷ kết bạn và bị chặn thì khoá ô soạn', async ({
  page,
  browser,
}) => {
  test.setTimeout(300_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  const failed = an.page.getByText('Chưa gửi được.', { exact: true })
  const again = an.page.getByRole('button', { name: 'Gửi lại' })
  const keys: string[] = []
  an.page.on('request', (request) => {
    if (request.method() === 'POST' && request.url().endsWith('/messages')) {
      keys.push(request.postDataJSON().clientMessageId)
    }
  })
  const exactlyOnce = async (text: string) => {
    // Mở lại trang khi tin chưa gửi xong là tự huỷ request của chính nó.
    await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)
    for (const { page: tab } of [an, binh]) {
      await tab.goto(path)
      await expect(region(tab).getByText(text, { exact: true })).toHaveCount(1)
    }
  }

  /** Server lưu tin nhưng phản hồi của lần gửi kế tiếp bị mất. `blind`: trang cũng không tải được gì
   *  mới, nếu không nó tự thấy tin đã lưu trước khi kịp bấm Gửi lại. */
  const loseAnswer = async (blind: boolean) => {
    let lost = false
    await an.page.route(/\/messages(\?|$)/, async (route) => {
      if (route.request().method() !== 'POST') return blind ? route.abort() : route.continue()
      if (lost) return route.continue()
      lost = true
      await route.fetch()
      await route.abort()
    })
  }

  // Phản hồi bị mất, realtime cũng không tới.
  await loseAnswer(true)
  await write(an.page, 'mất phản hồi')
  await expect(failed).toBeVisible()
  await again.click()
  await expect(failed).toHaveCount(0)
  // Dòng báo lỗi mất ngay khi bấm, yêu cầu gửi lại đi sau đó một chút.
  await expect.poll(() => keys.length).toBe(2)
  expect(keys[1]).toBe(keys[0])
  await an.page.unroute(/\/messages(\?|$)/)
  await exactlyOnce('mất phản hồi')

  // Phản hồi bị mất nhưng realtime báo có tin: trang tự nhận ra, không gửi lần hai.
  keys.length = 0
  await loseAnswer(false)
  await write(an.page, 'tự nhận ra')
  await expect(region(an.page).getByText('tự nhận ra', { exact: true })).toHaveCount(1)
  await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)
  await expect(failed).toHaveCount(0)
  expect(keys).toHaveLength(1)
  await an.page.unroute(/\/messages(\?|$)/)
  await exactlyOnce('tự nhận ra')

  // Mất mạng trước khi gửi.
  keys.length = 0
  await an.page.context().setOffline(true)
  await write(an.page, 'mất mạng')
  await expect(failed).toBeVisible()
  await an.page.context().setOffline(false)
  await again.click()
  await expect(failed).toHaveCount(0)
  // Dòng báo lỗi mất ngay khi bấm, yêu cầu gửi lại đi sau đó một chút.
  await expect.poll(() => keys.length).toBe(2)
  expect(keys[1]).toBe(keys[0])
  await exactlyOnce('mất mạng')

  /** Người bị ảnh hưởng gửi từ trang đang mở sẵn: bị từ chối, ô soạn khoá, tin cũ còn. */
  const refused = async (tab: Page) => {
    // Chờ sự kiện xoá cache "được nhắn" (NFR: không quá 2 giây).
    await tab.waitForTimeout(3_000)
    await write(tab, 'còn đó không')
    await expect(tab.getByText(LOCKED)).toBeVisible()
    await expect(tab.getByText('Chưa gửi được.', { exact: true })).toBeVisible()
    await expect(composer(tab)).toHaveCount(0)
  }
  const lockedForBoth = async (blocker?: Person) => {
    for (const person of [an, binh]) {
      await person.page.goto(path)
      await expect(person.page.getByText(LOCKED)).toBeVisible()
      await expect(composer(person.page)).toHaveCount(0)
      await expect(bubbles(person.page)).toHaveText(['mất phản hồi', 'tự nhận ra', 'mất mạng'])
      await expect(person.page.getByRole('link', { name: 'Danh sách đã chặn' })).toHaveCount(
        person === blocker ? 1 : 0,
      )
    }
  }

  // Huỷ kết bạn: An huỷ ở một tab khác, Bình đang mở trang.
  const elsewhere = await an.page.context().newPage()
  await binh.page.goto(path)
  await expect(composer(binh.page)).toBeVisible()
  await elsewhere.goto(`/u/${binh.username}`)
  await elsewhere.getByRole('button', { name: 'Bạn bè', exact: true }).click()
  await elsewhere.getByRole('button', { name: 'Huỷ kết bạn' }).click()
  await expect(elsewhere.getByRole('button', { name: 'Kết bạn' })).toBeVisible()
  await refused(binh.page)
  await lockedForBoth()

  // Kết bạn lại rồi chặn.
  await befriend(an, binh)
  await binh.page.goto(path)
  await expect(composer(binh.page)).toBeVisible()
  await elsewhere.goto(`/u/${binh.username}`)
  await elsewhere.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
  await elsewhere.getByRole('button', { name: 'Chặn' }).click()
  await elsewhere.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(elsewhere.getByRole('button', { name: `Bỏ chặn ${binh.name}` })).toBeVisible()
  await refused(binh.page)
  await lockedForBoth(an)

  // Bỏ chặn chưa đủ; kết bạn lại thì gửi được vào cuộc cũ.
  await elsewhere.goto('/friends/blocked')
  await elsewhere.getByRole('button', { name: `Bỏ chặn ${binh.name}` }).click()
  await expect(elsewhere.getByRole('button', { name: `Bỏ chặn ${binh.name}` })).toHaveCount(0)
  await lockedForBoth()
  await befriend(an, binh)
  expect(await chatFromProfile(an, binh)).toBe(path)
  await write(an.page, 'lại là bạn')
  await exactlyOnce('lại là bạn')
})

test('TC-042 cột theo bề rộng, hai phía, không có nút của chức năng chưa làm', async ({
  page,
  browser,
}) => {
  const [an, binh] = await friends(page, browser)
  await chatFromProfile(an, binh)
  await write(an.page, 'một')
  await write(an.page, 'hai')
  await expect(bubbles(an.page)).toHaveCount(2)
  await chatFromFriends(binh, an)
  await write(binh.page, 'ba')
  await write(binh.page, 'bốn')
  await expect(binh.page.getByText('Đang gửi…')).toHaveCount(0)
  await an.page.reload()
  await expect(bubbles(an.page)).toHaveCount(4)
  // Bình đang mở cuộc: tin mới được xem ngay, ảnh nằm dưới đúng tin đó.
  await write(an.page, 'năm')
  await expect(line(an.page, 'năm')).toContainText(`Đã xem: ${binh.name}`)
  await expect(seenLines(an.page)).toHaveCount(1)

  const info = an.page.getByRole('complementary', { name: 'Thông tin' })
  const open = an.page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
  const back = an.page.getByRole('button', { name: 'Quay lại' })
  await an.page.setViewportSize({ width: 1366, height: 800 })
  await expect(list(an.page), 'ba cột: danh sách').toBeVisible()
  await expect(info).toBeVisible()
  await expect(open).toBeHidden()
  await expect(back).toBeHidden()
  await expect(info.getByRole('switch', { name: 'Tắt thông báo' })).toBeVisible()
  const x = async (text: string) =>
    (await region(an.page).getByText(text, { exact: true }).boundingBox())!.x
  expect(await x('một'), 'tin của mình nằm bên phải').toBeGreaterThan(await x('ba'))
  await expect(region(an.page).locator('[data-avatar]')).toHaveCount(1)
  await expect(an.page.getByRole('button', { name: /Gọi|Đính kèm|Cảm xúc|Nhãn dán/ })).toHaveCount(
    0,
  )

  for (const width of [900, 390]) {
    await an.page.setViewportSize({ width, height: 800 })
    await expect(info).toBeHidden()
    // 900: danh sách và khung chat; 390: chỉ một phần.
    if (width === 900) await expect(list(an.page)).toBeVisible()
    else await expect(list(an.page)).toBeHidden()
    await expect(back).toBeVisible({ visible: width === 390 })
    await open.click()
    await expect(info).toBeVisible()
    await expect(composer(an.page)).toBeHidden()
    await an.page.getByRole('button', { name: 'Đóng thông tin' }).click()
    await expect(info).toBeHidden()
    await expect(open).toBeFocused()
  }
  // Vào từ hồ sơ (trang được tải lại): Quay lại thay trang chat bằng danh sách.
  await back.click()
  await expect(an.page).toHaveURL(/\/messages$/)
  await expect(list(an.page)).toBeVisible()
  await expect(composer(an.page)).toHaveCount(0)

  // Vào từ danh sách: Quay lại là lùi lịch sử, nút Back của điện thoại không nhảy qua lại.
  await row(an.page, binh.name).click()
  await expect(composer(an.page)).toBeVisible()
  await back.click()
  await expect(an.page).toHaveURL(/\/messages$/)
  await an.page.goForward()
  await expect(composer(an.page)).toBeVisible()
})

/** Bấm Tab (hay Shift+Tab) tới khi đứng ở `target`, rồi kiểm có viền tiêu điểm nhìn thấy được. */
async function tabTo(page: Page, target: Locator, key: 'Tab' | 'Shift+Tab' = 'Tab') {
  await expect(target).toBeVisible()
  const here = () =>
    target.evaluate((it) => it === document.activeElement, undefined, { timeout: 5_000 })
  for (let i = 0; i < 40 && !(await here()); i++) await page.keyboard.press(key)
  await expect(target).toBeFocused()
  await expect(target).not.toHaveCSS('box-shadow', 'none')
}

test('TC-037 mở cuộc, gửi, gửi lại, tải lại, xem thông tin và quay lại chỉ bằng bàn phím', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  await an.page.setViewportSize({ width: 390, height: 600 })
  await an.page.goto('/friends/all')
  await tabTo(an.page, an.page.getByRole('button', { name: `Nhắn tin ${binh.name}` }))
  await an.page.keyboard.press('Enter')
  await expect(composer(an.page)).toBeFocused()
  const path = new URL(an.page.url()).pathname

  await an.page.keyboard.type('bằng bàn phím')
  await an.page.keyboard.press('Enter')
  await expect(bubbles(an.page)).toHaveText(['bằng bàn phím'])
  await expect(composer(an.page)).toBeFocused()

  // Gửi lại.
  await an.page.context().setOffline(true)
  await an.page.keyboard.type('mất mạng')
  await an.page.keyboard.press('Enter')
  await expect(an.page.getByText('Chưa gửi được.', { exact: true })).toBeVisible()
  await an.page.context().setOffline(false)
  await tabTo(an.page, an.page.getByRole('button', { name: 'Gửi lại' }), 'Shift+Tab')
  await an.page.keyboard.press('Enter')
  await expect(an.page.getByRole('button', { name: 'Gửi lại' })).toHaveCount(0)
  await expect(composer(an.page)).toBeFocused()

  // Thử lại khi tải lỗi. Chặn mọi lần tải: ở bản development React chạy effect hai lần.
  await an.page.route(/\/messages$/, (route) => route.abort())
  await an.page.reload()
  await tabTo(an.page, an.page.getByRole('button', { name: 'Thử lại' }))
  await an.page.unroute(/\/messages$/)
  await an.page.keyboard.press('Enter')
  await expect(bubbles(an.page)).toHaveCount(2)

  // Tải tin cũ hơn. Chặn yêu cầu để nút không tự biến mất khi tiêu điểm kéo khung lên đầu.
  await binh.page.goto(path)
  for (let i = 0; i < 55; i++) await post(binh.page, path, `tin ${i}`)
  await an.page.route(/\/messages\?before=/, (route) => route.abort())
  await an.page.reload()
  await expect(composer(an.page)).toBeFocused()
  const older = an.page.getByRole('button', { name: /Tải tin cũ hơn|Đang tải|Thử tải lại tin cũ/ })
  await tabTo(an.page, older, 'Shift+Tab')
  await expect(an.page.getByRole('button', { name: 'Thử tải lại tin cũ' })).toBeFocused()
  await an.page.unroute(/\/messages\?before=/)
  await an.page.keyboard.press('Enter')
  await expect(bubbles(an.page)).toHaveCount(57)

  const info = an.page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
  await tabTo(an.page, info, 'Shift+Tab')
  await an.page.keyboard.press('Enter')
  await expect(an.page.getByRole('button', { name: 'Đóng thông tin' })).toBeFocused()
  await an.page.keyboard.press('Escape')
  await expect(info).toBeFocused()

  await tabTo(an.page, an.page.getByRole('button', { name: 'Quay lại' }), 'Shift+Tab')
  await an.page.keyboard.press('Enter')
  await expect(an.page).toHaveURL(/\/messages$/)

  // Mở cuộc từ danh sách và tắt thông báo, chỉ bằng bàn phím.
  await tabTo(an.page, row(an.page, binh.name))
  await an.page.keyboard.press('Enter')
  await expect(bubbles(an.page)).not.toHaveCount(0)
  await tabTo(an.page, info)
  await an.page.keyboard.press('Enter')
  const mute = an.page.getByRole('switch', { name: 'Tắt thông báo' })
  await tabTo(an.page, mute)
  await an.page.keyboard.press('Space')
  await expect(mute).toHaveAttribute('aria-checked', 'true')
  await an.page.keyboard.press('Escape')
  await tabTo(an.page, an.page.getByRole('button', { name: 'Quay lại' }), 'Shift+Tab')
  await an.page.keyboard.press('Enter')
  await expect(an.page).toHaveURL(/\/messages$/)
  await expect(row(an.page, binh.name).getByRole('img', { name: 'Đã tắt thông báo' })).toBeVisible()
})

test('TC-008 tài khoản mới, thứ tự, số ở tab, tắt thông báo và chấm online', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const an = await newPerson(page, 'An')
  await an.page.goto('/messages')
  await expect(an.page.getByText(/Bạn chưa có cuộc trò chuyện nào/)).toBeVisible()
  await expect(an.page.getByRole('link', { name: 'Đến danh sách bạn bè' })).toBeVisible()

  const binh = await another(browser, 'Binh')
  const cuc = await another(browser, 'Cuc')
  await befriend(an, binh)
  await befriend(an, cuc)
  await an.page.goto('/')
  const fromBinh = await chatFromProfile(binh, an)
  await write(binh.page, 'Bình viết trước')
  await expect(binh.page.getByText('Đang gửi…')).toHaveCount(0)
  await chatFromProfile(cuc, an)
  await write(cuc.page, 'Cúc viết sau')
  await expect(cuc.page.getByText('Đang gửi…')).toHaveCount(0)
  await unreadTab(an.page, 2)

  await an.page.goto('/messages')
  await expect(an.page.getByText('Chọn một cuộc trò chuyện để đọc và trả lời.')).toBeVisible()
  await expect(list(an.page).getByRole('link')).toHaveText([/Cuc Nguyen/, /Binh Nguyen/])
  await expect(list(an.page).getByRole('img', { name: 'Đang online' })).toHaveCount(2)
  await unreadTab(an.page, 2)

  await row(an.page, binh.name).click()
  await expect(bubbles(an.page)).toHaveText(['Bình viết trước'])
  await unreadTab(an.page, 1)
  await expect(row(an.page, binh.name)).not.toContainText('Chưa đọc')

  const mute = await muteSwitch(an.page)
  await mute.click()
  await expect(row(an.page, binh.name).getByRole('img', { name: 'Đã tắt thông báo' })).toBeVisible()
  await row(an.page, cuc.name).click()
  await unreadTab(an.page, 0)
  await binh.page.goto(fromBinh)
  await write(binh.page, 'im lặng')
  await expect(row(an.page, binh.name)).toContainText('im lặng')
  await expect(row(an.page, binh.name)).toContainText('Chưa đọc')
  await expect(list(an.page).getByRole('link').first()).toContainText(binh.name)
  await unreadTab(an.page, 0)
  await expect(toast(an.page)).toHaveCount(0)

  // Bật lại thì cuộc đó được tính.
  await row(an.page, binh.name).click()
  await (await muteSwitch(an.page)).click()
  await expect(mute).toHaveAttribute('aria-checked', 'false')
  await row(an.page, cuc.name).click()
  await write(binh.page, 'nghe lại rồi')
  await unreadTab(an.page, 1)
})

test('TC-010 hai tab mỗi người, 50 tin từng tin một, p95 không quá 2 giây', async ({
  page,
  browser,
}) => {
  test.setTimeout(420_000)
  const [an, binh] = await friends(page, browser)
  const cuc = await another(browser, 'Cuc')
  await befriend(cuc, binh)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  // Đủ tin để kéo lên được; của Bình nên không tính vào hạn mức của An.
  for (let i = 0; i < 40; i++) await post(binh.page, path, `tin cũ ${i}`)
  const other = await chatFromProfile(cuc, binh)
  await write(cuc.page, 'Cúc chào')
  await expect(cuc.page.getByText('Đang gửi…')).toHaveCount(0)

  const anToo = await an.page.context().newPage()
  await anToo.goto(path)
  await expect(composer(anToo)).toBeVisible()
  const binhToo = await binh.page.context().newPage()
  await binhToo.goto('/messages')
  // Rời trang trước khi báo đọc xong thì cuộc của Cúc còn chưa đọc.
  const seen = binh.page.waitForResponse(/\/conversations\/[^/]+\/read$/)
  await binh.page.goto(other)
  await seen
  await binh.page.goto('/')
  await unreadTab(binh.page, 0)
  const bell = binh.page.getByRole('button', { name: /^Thông báo/ })
  const twoRequests = 'Thông báo, 2 chưa đọc'
  await expect(bell).toHaveAccessibleName(twoRequests)

  const times: number[] = []
  const send = async (from: number, watch = binh.page) => {
    for (let i = from; i < from + 10; i++) {
      const text = `đo ${String(i).padStart(2, '0')}.`
      await composer(an.page).fill(text)
      const start = Date.now()
      await composer(an.page).press('Enter')
      // Thấy ở bất kỳ chỗ nào đang hiện: thông báo ngắn, danh sách hay khung chat.
      await watch.getByText(text).first().waitFor({ timeout: 10_000 })
      times.push(Date.now() - start)
      await expect(region(anToo).getByText(text)).toBeVisible()
      await expect(toast(anToo)).toHaveCount(0)
    }
  }

  // 1. Ở trang chủ.
  await send(0)
  await expect(toast(binh.page)).toContainText(an.name)
  await unreadTab(binh.page, 1)
  await unreadTab(binhToo, 1)

  // 2. Đang ở cuộc khác.
  await binh.page.goto(other)
  await expect(composer(binh.page)).toBeVisible()
  await send(10)
  await expect(toast(binh.page)).toContainText(an.name)
  await unreadTab(binhToo, 1)

  // 3. Đang ở đúng cuộc đó.
  await binh.page.goto(path)
  await expect(composer(binh.page)).toBeVisible()
  await unreadTab(binh.page, 0)
  await unreadTab(binhToo, 0)
  await send(20)
  await expect(toast(binh.page)).toHaveCount(0)
  await unreadTab(binh.page, 0)
  await unreadTab(binhToo, 0)

  // 4. Đang kéo lên đọc tin cũ.
  await region(binh.page).evaluate((box) => (box.scrollTop = box.scrollHeight / 3))
  const top = () => region(binh.page).evaluate((box) => box.scrollTop)
  const reading = await top()
  await send(30)
  expect(await top(), 'chỗ đang đọc bị dịch').toBe(reading)
  await expect(binh.page.getByRole('button', { name: 'Tin nhắn mới' })).toBeVisible()
  await expect(toast(binh.page)).toHaveCount(0)
  await unreadTab(binhToo, 1)
  await binh.page.getByRole('button', { name: 'Tin nhắn mới' }).click()
  await expect(bubbles(binh.page).last()).toHaveText('đo 39.')
  await unreadTab(binhToo, 0)

  // 5. Đã tắt thông báo.
  const saved = binh.page.waitForResponse(/\/mute$/)
  await (await muteSwitch(binh.page)).click()
  // Tải lại trang trước khi lưu xong là tự huỷ request.
  await saved
  await binh.page.goto('/')
  // Cuộc đã tắt thì trang chủ không hiện chữ của nó ở đâu cả: xem ở tab đang đứng ở danh sách.
  await send(40, binhToo)
  await expect(toast(binh.page)).toHaveCount(0)
  await unreadTab(binh.page, 0)
  await unreadTab(binhToo, 0)
  await expect(row(binhToo, an.name)).toContainText('Chưa đọc')

  await expect(bell, 'số ở chuông đổi').toHaveAccessibleName(twoRequests)
  times.sort((a, b) => a - b)
  const at = (p: number) => times[Math.ceil(times.length * p) - 1]
  console.log(`TC-010: ${times.length} tin, p50=${at(0.5)} ms, p95=${at(0.95)} ms`)
  expect(at(0.95)).toBeLessThanOrEqual(2_000)
})

test('TC-011 mất mạng 55 tin: đủ, đúng thứ tự, chỗ đang đọc giữ nguyên', async ({
  page,
  browser,
}) => {
  test.setTimeout(480_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await write(an.page, 'trước khi mất mạng')
  await expect(bubbles(binh.page)).toHaveCount(1)
  await binh.page.evaluate(() => Object.assign(window, { notReloaded: true }))
  const all = ['trước khi mất mạng']
  const whileOffline = async (name: string) => {
    await binh.page.context().setOffline(true)
    for (let i = 0; i < 55; i++) {
      all.push(`${name} ${i}`)
      await post(an.page, path, all.at(-1)!)
    }
    await binh.page.context().setOffline(false)
  }
  /** Kéo lên tới đầu rồi so toàn bộ. */
  const everything = async () => {
    await expect
      .poll(
        async () => {
          await region(binh.page).evaluate((box) => (box.scrollTop = 0))
          return bubbles(binh.page).count()
        },
        { timeout: 30_000 },
      )
      .toBe(all.length)
    await expect(bubbles(binh.page)).toHaveText(all)
  }

  // Đang ở cuối.
  await whileOffline('lỡ')
  await expect(bubbles(binh.page).last()).toHaveText(all.at(-1)!, { timeout: 30_000 })
  await expect(bubbles(binh.page).last()).toBeInViewport()
  await everything()

  // Đang đọc tin cũ. Chờ hết cửa sổ 60 tin một phút của An.
  await binh.page.waitForTimeout(61_000)
  await region(binh.page).evaluate((box) => (box.scrollTop = box.scrollHeight / 2))
  const reading = region(binh.page).getByText('lỡ 25', { exact: true })
  await reading.scrollIntoViewIfNeeded()
  const before = (await reading.boundingBox())!.y
  await whileOffline('lỡ tiếp')
  await expect(binh.page.getByRole('button', { name: 'Tin nhắn mới' })).toBeVisible({
    timeout: 30_000,
  })
  expect(
    Math.abs((await reading.boundingBox())!.y - before),
    'chỗ đọc bị dịch',
  ).toBeLessThanOrEqual(2)
  await binh.page.getByRole('button', { name: 'Tin nhắn mới' }).click()
  await expect(bubbles(binh.page).last()).toHaveText(all.at(-1)!)
  await everything()
  expect(await binh.page.evaluate(() => 'notReloaded' in window), 'trang bị tải lại').toBe(true)
})

test('TC-013 Đã gửi, Đã nhận, Đã xem trên hai trình duyệt, mỗi lần đổi không quá 2 giây', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  // Đủ tin để Bình kéo lên thì tin mới nằm ngoài phần đang hiện.
  for (let i = 0; i < 30; i++) await post(binh.page, path, `tin cũ ${i}`)
  await expect(line(an.page, 'tin cũ 29')).toBeVisible()

  const times: string[] = []
  /** `act` là việc làm đổi trạng thái; đo từ lúc nó xong tới khi An thấy. */
  const within = async (what: string, act: () => Promise<unknown>, seen: () => Promise<void>) => {
    await act()
    const start = Date.now()
    await seen()
    const took = Date.now() - start
    times.push(`${what}: ${took} ms`)
    expect(took, what).toBeLessThanOrEqual(2_000)
  }
  const shows = (text: string, word: string) =>
    expect(line(an.page, text).getByText(word, { exact: true })).toBeVisible()
  /** Đợi đủ lâu cho một lần đổi rồi mới kết luận là không đổi. */
  const stays = async (text: string, word: string) => {
    await an.page.waitForTimeout(2_000)
    await shows(text, word)
    await expect(seenLines(an.page)).toHaveCount(0)
  }

  // 1. Bình không mở ứng dụng.
  await binh.page.goto('about:blank')
  await within(
    'B offline, Đã gửi',
    () => write(an.page, 'tin một'),
    () => shows('tin một', 'Đã gửi'),
  )
  await stays('tin một', 'Đã gửi')

  // 2. Bình mở trang khác của ứng dụng: có danh sách là đã nhận. Không tính giờ tải trang.
  const loaded = binh.page.waitForResponse(/\/conversations(\?|$)/)
  await within(
    'B ở trang khác, Đã nhận',
    async () => {
      await binh.page.goto('/', { waitUntil: 'commit' })
      await loaded
    },
    () => shows('tin một', 'Đã nhận'),
  )
  await stays('tin một', 'Đã nhận')

  // 3. Bình mở cuộc nhưng tab ẩn.
  await setHidden(binh.page, true)
  await tab(binh.page).click()
  await row(binh.page, an.name).click()
  await expect(line(binh.page, 'tin một')).toBeAttached()
  await within(
    'B tab ẩn, Đã nhận',
    () => write(an.page, 'tin hai'),
    () => shows('tin hai', 'Đã nhận'),
  )
  await stays('tin hai', 'Đã nhận')

  // 4. Bình nhìn cuộc đó nhưng tin nằm dưới phần đang hiện.
  await region(binh.page).evaluate((box) => (box.scrollTop = 0))
  await expect(line(binh.page, 'tin hai')).not.toBeInViewport()
  await setHidden(binh.page, false)
  await within(
    'B kéo lên, Đã nhận',
    () => write(an.page, 'tin ba'),
    () => shows('tin ba', 'Đã nhận'),
  )
  await stays('tin ba', 'Đã nhận')

  // 5. Bình thấy tin.
  await within(
    'B thấy tin, Đã xem',
    () => binh.page.getByRole('button', { name: 'Tin nhắn mới' }).click(),
    () => expect(line(an.page, 'tin ba')).toContainText(`Đã xem: ${binh.name}`),
  )
  const same = async () => {
    await expect(line(an.page, 'tin ba')).toContainText(`Đã xem: ${binh.name}`)
    await expect(seenLines(an.page)).toHaveCount(1)
    await expect(region(an.page).getByText(/^Đã (gửi|nhận)$/)).toHaveCount(0)
  }
  await same()

  await an.page.reload()
  await same()
  console.log(`TC-013: ${times.join('; ')}`)
})

const RECALLED = 'Tin nhắn đã được thu hồi'
const RECALLED_MINE = 'Bạn đã thu hồi một tin nhắn'

/** Gọi API bằng phiên của tab. */
function api(page: Page, method: string, url: string, body?: object) {
  return page.evaluate(
    async ({ method, url, body }) => {
      const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
      const token = JSON.parse(sessionStorage.getItem(key)!).access_token
      const answer = await fetch(url, {
        method,
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: body && JSON.stringify(body),
      })
      const text = await answer.text()
      return { status: answer.status, body: text ? JSON.parse(text) : undefined }
    },
    { method, url, body },
  )
}
const messagesUrl = (path: string) => `/api/conversations/${path.split('/').pop()}/messages`

/** Gửi qua API, đụng hạn mức 60 tin một phút thì chờ tới giờ gửi lại. */
async function patiently(page: Page, path: string, text: string, replyToSeq?: number) {
  const body = { clientMessageId: crypto.randomUUID(), text, replyToSeq }
  for (;;) {
    const answer = await api(page, 'POST', messagesUrl(path), body)
    if (answer.status !== 429) {
      expect(answer.status, `gửi "${text}"`).toBe(201)
      return answer.body.seq as number
    }
    await page.waitForTimeout(Math.max(1_000, Date.parse(answer.body.retryAt) - Date.now() + 500))
  }
}

const seqs = (page: Page) =>
  bubbles(page).evaluateAll((all) => all.map((it) => Number((it as HTMLElement).dataset.seq)))
const quoteIn = (page: Page, text: string) =>
  line(page, text).getByRole('button', { name: /^Tới tin gốc: / })
const actionIn = (page: Page, text: string, name: 'Trả lời' | 'Thu hồi') =>
  line(page, text).getByRole('button', { name, exact: true })
const bubble = (page: Page, text: string) => bubbles(page).getByText(text, { exact: true })
const recallDialog = (page: Page) => page.getByRole('dialog', { name: 'Thu hồi tin nhắn?' })
const replyBar = (page: Page) => page.getByRole('group', { name: /^Đang trả lời/ })

/** Đưa chuột vào tin rồi bấm nút của nó. */
async function choose(page: Page, text: string, name: 'Trả lời' | 'Thu hồi') {
  await bubble(page, text).hover()
  await actionIn(page, text, name).click()
}
async function recall(page: Page, text: string) {
  await choose(page, text, 'Thu hồi')
  await recallDialog(page).getByRole('button', { name: 'Thu hồi', exact: true }).click()
  await expect(recallDialog(page)).toHaveCount(0)
}

test('TC-015 trả lời tin 3 trong 500 tin, tới tin gốc và kéo xuống liền mạch', async ({
  page,
  browser,
}) => {
  // 500 tin, mỗi người 60 tin một phút.
  test.setTimeout(900_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await an.page.goto('/')
  const original = `gốc ${'x'.repeat(296)}`
  for (let i = 1; i <= 500; i++) {
    await patiently(i % 2 ? an.page : binh.page, path, i === 3 ? original : `tin ${i}`)
  }
  await patiently(binh.page, path, 'đáp tin ba', 3)

  await an.page.goto(path)
  await expect(bubbles(an.page)).toHaveCount(50)
  await expect(quoteIn(an.page, 'đáp tin ba')).toHaveText(original.slice(0, 100))
  await expect(line(an.page, 'đáp tin ba')).toContainText(`${binh.name} đã trả lời bạn`)
  await quoteIn(an.page, 'đáp tin ba').click()
  const found = region(an.page).locator('[data-seq="3"]')
  await expect(found).toBeFocused()
  await expect(found).toBeInViewport()
  await expect(found).toHaveAttribute('data-marked', 'true')
  await expect(bubbles(an.page)).toHaveCount(50)
  await expect(an.page.getByRole('button', { name: 'Tới tin mới nhất' })).toBeVisible()

  for (let count = 100; count < 551; count += 50) {
    const shown = Math.min(count, 501)
    await region(an.page).evaluate((box) => (box.scrollTop = box.scrollHeight))
    await expect(bubbles(an.page)).toHaveCount(shown)
    expect(await seqs(an.page)).toEqual(Array.from({ length: shown }, (_, i) => i + 1))
  }
  await expect(
    an.page.getByRole('button', { name: /^(Tin nhắn mới|Tới tin mới nhất)$/ }),
  ).toHaveCount(0)
})

test('TC-016 thu hồi: huỷ, người kia thấy trong 2 giây, trích dẫn, danh sách, chưa kịp lấy', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  const random = () => crypto.randomUUID().replaceAll('-', '')
  const quoted = random()
  const last = random()
  await write(an.page, quoted)
  await choose(binh.page, quoted, 'Trả lời')
  await expect(replyBar(binh.page)).toContainText(an.name)
  await write(binh.page, 'đáp lại')
  await expect(quoteIn(an.page, 'đáp lại')).toHaveText(quoted)
  await write(an.page, last)
  await expect(bubble(binh.page, last)).toBeVisible()

  await choose(an.page, last, 'Thu hồi')
  await recallDialog(an.page).getByRole('button', { name: 'Huỷ' }).click()
  await expect(recallDialog(an.page)).toHaveCount(0)
  await expect(bubble(an.page, last)).toBeFocused()

  // Bấm giờ từ trước khi mở nút, để số đo không ngắn hơn thật.
  const start = Date.now()
  await recall(an.page, last)
  await expect(bubbles(binh.page).last()).toHaveText(RECALLED)
  const took = Date.now() - start
  console.log(`TC-016: người kia thấy đã thu hồi sau ${took} ms`)
  expect(took).toBeLessThanOrEqual(2_000)
  await expect(bubbles(an.page).last()).toHaveText(RECALLED_MINE)
  await expect(row(an.page, binh.name)).toContainText(RECALLED_MINE)
  await expect(row(binh.page, an.name)).toContainText(RECALLED)
  await expect(row(an.page, binh.name)).not.toContainText('Bạn: ')

  // Thu hồi lần hai vẫn thành công; tin của người khác thì bị từ chối.
  const [, , seq] = await seqs(an.page)
  expect((await api(an.page, 'DELETE', `${messagesUrl(path)}/${seq}`)).status).toBe(204)
  expect((await api(binh.page, 'DELETE', `${messagesUrl(path)}/${seq}`)).status).toBe(403)

  await recall(an.page, quoted)
  await expect(quoteIn(binh.page, 'đáp lại')).toHaveText(RECALLED)
  for (const { page: tab } of [an, binh]) {
    await tab.reload()
    await expect(bubbles(tab)).toHaveCount(3)
    for (const text of [quoted, last]) await expect(tab.locator('body')).not.toContainText(text)
  }

  // Thu hồi trước khi ứng dụng của Bình kịp lấy tin.
  const unseen = random()
  await binh.page.goto('/')
  let blocked = 0
  await binh.page.route(/\/api\/conversations\/[^/]+\/messages/, (route) => {
    blocked++
    return route.abort()
  })
  await write(an.page, unseen)
  await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)
  await expect.poll(() => blocked, { message: 'tín hiệu tin mới đã tới' }).toBeGreaterThan(0)
  await recall(an.page, unseen)
  await expect(toast(binh.page)).toHaveCount(0)
  await binh.page.unroute(/\/api\/conversations\/[^/]+\/messages/)
  await binh.page.goto('/messages')
  await expect(row(binh.page, an.name)).toContainText(RECALLED)
  await row(binh.page, an.name).click()
  await expect(bubbles(binh.page).last()).toHaveText(RECALLED)
  await expect(binh.page.locator('body')).not.toContainText(unseen)
})

test('TC-011 tin bị thu hồi lúc mất mạng: nối lại thì hết chữ cũ, chỗ đọc giữ nguyên', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  for (let i = 1; i <= 40; i++) {
    await post(an.page, path, i === 20 ? 'sắp bị thu hồi' : `tin ${i}`)
  }
  await expect(bubbles(binh.page)).toHaveCount(40)
  await binh.page.evaluate(() => Object.assign(window, { notReloaded: true }))
  await bubble(binh.page, 'sắp bị thu hồi').scrollIntoViewIfNeeded()
  const reading = bubble(binh.page, 'tin 21')
  const before = (await reading.boundingBox())!.y

  await binh.page.context().setOffline(true)
  await recall(an.page, 'sắp bị thu hồi')
  await binh.page.context().setOffline(false)

  await expect(region(binh.page).locator('[data-seq="20"]')).toHaveText(RECALLED, {
    timeout: 30_000,
  })
  await expect(binh.page.locator('body')).not.toContainText('sắp bị thu hồi')
  expect(
    Math.abs((await reading.boundingBox())!.y - before),
    'chỗ đọc bị dịch',
  ).toBeLessThanOrEqual(4)
  expect(await binh.page.evaluate(() => 'notReloaded' in window), 'trang bị tải lại').toBe(true)
})

test('TC-042 mở nút của tin bằng chuột, bàn phím và chạm', async ({ page, browser }) => {
  test.setTimeout(180_000)
  const an = await newPerson(page, 'An')
  const touch = await browser.newContext({ hasTouch: true, viewport: { width: 390, height: 800 } })
  const binh = await newPerson(await touch.newPage(), 'Binh')
  await befriend(an, binh)
  const path = await chatFromProfile(an, binh)
  await write(an.page, 'của An')
  await chatFromFriends(binh, an)
  await write(binh.page, 'của Bình')
  await expect(bubble(an.page, 'của Bình')).toBeVisible()
  const buttons = region(an.page).getByRole('button', { name: /^(Trả lời|Thu hồi)$/ })

  // Chuột.
  await expect(buttons).toHaveCount(0)
  await bubble(an.page, 'của Bình').hover()
  await expect(buttons).toHaveCount(1)
  await expect(actionIn(an.page, 'của Bình', 'Trả lời')).toBeVisible()
  await bubble(an.page, 'của An').hover()
  await expect(buttons).toHaveCount(2)

  // Bàn phím.
  await composer(an.page).click()
  await tabTo(an.page, bubble(an.page, 'của Bình'), 'Shift+Tab')
  await an.page.keyboard.press('ArrowUp')
  await expect(bubble(an.page, 'của An')).toBeFocused()
  await expect(actionIn(an.page, 'của An', 'Thu hồi')).toBeVisible()

  // Chạm giữ.
  const session = await touch.newCDPSession(binh.page)
  const hold = async (text: string) => {
    const box = (await bubble(binh.page, text).boundingBox())!
    const point = { x: box.x + box.width / 2, y: box.y + box.height / 2 }
    await session.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [point] })
    await binh.page.waitForTimeout(700)
    await session.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
  }
  await hold('của Bình')
  await expect(actionIn(binh.page, 'của Bình', 'Thu hồi')).toBeVisible()
  await expect(actionIn(binh.page, 'của Bình', 'Trả lời')).toBeVisible()
  await hold('của An')
  await expect(actionIn(binh.page, 'của An', 'Trả lời')).toBeVisible()
  await expect(region(binh.page).getByRole('button', { name: 'Thu hồi' })).toHaveCount(0)
  expect(new URL(binh.page.url()).pathname).toBe(path)
})

test('TC-037 trả lời, tới tin gốc và thu hồi chỉ bằng bàn phím', async ({ page, browser }) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  await an.page.setViewportSize({ width: 390, height: 600 })
  await chatFromProfile(an, binh)
  await write(an.page, 'câu đầu')
  await write(an.page, 'câu hai')
  await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)

  await tabTo(an.page, bubble(an.page, 'câu hai'), 'Shift+Tab')
  await an.page.keyboard.press('Home')
  await expect(bubble(an.page, 'câu đầu')).toBeFocused()
  await tabTo(an.page, actionIn(an.page, 'câu đầu', 'Trả lời'))
  await an.page.keyboard.press('Enter')
  await expect(composer(an.page)).toBeFocused()
  await expect(replyBar(an.page)).toContainText('câu đầu')
  await an.page.keyboard.press('Escape')
  await expect(replyBar(an.page)).toHaveCount(0)

  await tabTo(an.page, bubble(an.page, 'câu đầu'), 'Shift+Tab')
  await tabTo(an.page, actionIn(an.page, 'câu đầu', 'Trả lời'))
  await an.page.keyboard.press('Enter')
  await an.page.keyboard.type('câu đáp')
  await an.page.keyboard.press('Enter')
  await expect(quoteIn(an.page, 'câu đáp')).toHaveText('câu đầu')
  await expect(an.page.getByText('Đang gửi…')).toHaveCount(0)

  // Điểm dừng Tab còn ở tin vừa trả lời: End tới tin mới nhất, rồi Tab qua các nút tới trích dẫn.
  await tabTo(an.page, bubble(an.page, 'câu đầu'), 'Shift+Tab')
  await an.page.keyboard.press('End')
  await expect(bubble(an.page, 'câu đáp')).toBeFocused()
  await tabTo(an.page, quoteIn(an.page, 'câu đáp'))
  await an.page.keyboard.press('Enter')
  await expect(bubble(an.page, 'câu đầu')).toBeFocused()

  // Chuột đứng yên giữa một danh sách dài hơn khung: khung cuộn theo tiêu điểm, nút vẫn phải theo
  // tin đang đứng.
  const path = new URL(an.page.url()).pathname
  await binh.page.goto(path)
  for (let i = 1; i <= 20; i++) await post(binh.page, path, `dài ${i}`)
  await expect(bubble(an.page, 'dài 20')).toBeVisible()
  const box = (await region(an.page).boundingBox())!
  await an.page.mouse.move(box.x + box.width / 2, box.y + box.height / 2)
  for (const [key, text] of [
    ['End', 'dài 20'],
    ['Home', 'câu đầu'],
  ]) {
    await an.page.keyboard.press(key)
    await expect(bubble(an.page, text)).toBeFocused()
    await an.page.keyboard.press('Tab')
    await expect(actionIn(an.page, text, 'Trả lời')).toBeFocused()
    await an.page.keyboard.press('Enter')
    await expect(replyBar(an.page)).toContainText(text)
    await an.page.keyboard.press('Escape')
    await expect(replyBar(an.page)).toHaveCount(0)
    await tabTo(an.page, bubble(an.page, text), 'Shift+Tab')
  }

  await tabTo(an.page, actionIn(an.page, 'câu đầu', 'Thu hồi'))
  await an.page.keyboard.press('Enter')
  await expect(recallDialog(an.page).getByRole('button', { name: 'Huỷ' })).toBeFocused()
  await an.page.keyboard.press('Escape')
  await expect(recallDialog(an.page)).toHaveCount(0)
  await expect(bubble(an.page, 'câu đầu')).toBeFocused()

  await tabTo(an.page, actionIn(an.page, 'câu đầu', 'Thu hồi'))
  await an.page.keyboard.press('Enter')
  await tabTo(an.page, recallDialog(an.page).getByRole('button', { name: 'Thu hồi' }))
  await an.page.keyboard.press('Enter')
  await expect(region(an.page).locator('[data-seq="1"]')).toBeFocused()
  await expect(region(an.page).locator('[data-seq="1"]')).toHaveText(RECALLED_MINE)
})

test('TC-011 ảnh xử lý xong lúc mất mạng: nối lại thì ảnh hiện, không tải lại trang', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await binh.page.evaluate(() => Object.assign(window, { notReloaded: true }))
  const pictures = await numbered(an.page, 1)

  await binh.page.context().setOffline(true)
  await sendPictures(an.page, pictures)
  await expect
    .poll(async () => (await loadedPictures(an.page, 'li[data-row]')).length, { timeout: 30_000 })
    .toBe(1)
  await binh.page.context().setOffline(false)

  await expect
    .poll(async () => (await loadedPictures(binh.page, 'li[data-row]')).length, {
      timeout: 30_000,
    })
    .toBe(1)
  expect(await binh.page.evaluate(() => 'notReloaded' in window), 'trang bị tải lại').toBe(true)
})

test('TC-015 trả lời tin chỉ có ảnh: trích dẫn ghi Ảnh, bấm thì tới', async ({ page, browser }) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await sendPictures(an.page, await numbered(an.page, 1))
  const picture = region(binh.page).locator('[data-seq="1"]')
  await expect(picture).toHaveCount(1)
  await expect(row(binh.page, an.name)).toContainText('Đã gửi một ảnh')
  await picture.focus()
  await region(binh.page).getByRole('button', { name: 'Trả lời', exact: true }).click()
  await expect(replyBar(binh.page)).toContainText('Ảnh')
  await write(binh.page, 'đẹp quá')

  await expect(quoteIn(an.page, 'đẹp quá')).toHaveText('Ảnh')
  await quoteIn(an.page, 'đẹp quá').click()
  await expect(region(an.page).locator('[data-seq="1"]')).toBeFocused()
})

test('TC-016 thu hồi tin có hai ảnh: người kia mất ảnh trong 2 giây, ảnh lớn đóng', async ({
  page,
  browser,
}) => {
  test.setTimeout(180_000)
  const [an, binh] = await friends(page, browser)
  await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await sendPictures(an.page, await numbered(an.page, 2), 'hai ảnh')
  await expect
    .poll(async () => (await loadedPictures(binh.page, 'li[data-row]')).length, {
      timeout: 30_000,
    })
    .toBe(2)
  await region(binh.page).getByRole('button', { name: 'Xem ảnh 1 trên 2' }).click()
  await expect(binh.page.getByRole('dialog', { name: 'Xem ảnh' })).toBeVisible()

  await recall(an.page, 'hai ảnh')

  await expect(binh.page.getByRole('dialog', { name: 'Xem ảnh' })).toHaveCount(0, {
    timeout: 2_000,
  })
  await expect(region(binh.page).locator('img[data-picture]')).toHaveCount(0)
  await expect(bubbles(binh.page).last()).toHaveText(RECALLED)
})

const searchBox = (page: Page) => page.getByRole('searchbox', { name: 'Tìm trong tin nhắn' })
const found = (page: Page) => page.getByRole('navigation', { name: 'Kết quả tìm kiếm' })
const hits = (page: Page) => found(page).getByRole('link')
// Tin vào bản sao để tìm sau khi gửi một lúc: chờ tới khi tìm thấy rồi mới gõ.
const searchable = (page: Page, q: string) =>
  expect
    .poll(async () => {
      const answer = await api(page, 'POST', '/api/conversations/search', { q })
      return answer.body.messages.length
    })
    .toBeGreaterThan(0)
const unseeable = (page: Page) => page.getByText('Bạn không còn xem được cuộc trò chuyện này.')
const userId = (page: Page) =>
  page.evaluate(() => {
    const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
    return JSON.parse(sessionStorage.getItem(key)!).profile.sub as string
  })

test('TC-030 ba cách gõ, 45 tin qua các trang, tới tin cũ nhất, nhóm đã rời', async ({
  page,
  browser,
}) => {
  test.setTimeout(300_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await patiently(an.page, path, 'Mai đi Đà Nẵng 1')
  for (let i = 2; i <= 45; i++) {
    await patiently(i % 2 ? an.page : binh.page, path, `Mai đi Đà Nẵng ${i}`)
  }
  for (let i = 0; i < 15; i++) await patiently(binh.page, path, `chuyện khác ${i}`)
  const chi = await another(browser, 'Chi')
  await befriend(an, chi)
  const made = await api(an.page, 'POST', '/api/conversations/groups', {
    clientRequestId: crypto.randomUUID(),
    name: 'Nhom ban',
    memberIds: [await userId(binh.page), await userId(chi.page)],
  })
  expect(made.status).toBe(201)
  await patiently(an.page, `/messages/${made.body.id}`, 'Hẹn ở Hội An')
  await searchable(an.page, 'hoi an')

  await an.page.goto('/messages')
  for (const word of ['da nang', 'ĐÀ NẴNG', 'nan']) {
    await searchBox(an.page).fill(word)
    await expect(hits(an.page).first()).toContainText('Mai đi Đà Nẵng 45')
  }
  for (const count of [40, 45]) {
    await hits(an.page).last().scrollIntoViewIfNeeded()
    await expect.poll(() => hits(an.page).count()).toBeGreaterThanOrEqual(count)
  }
  await expect(hits(an.page)).toHaveCount(45)
  await hits(an.page).last().click()
  const oldest = region(an.page).locator('[data-seq="1"]')
  await expect(oldest).toBeInViewport()
  await expect(oldest).toHaveAttribute('data-marked')
  await expect(oldest).toBeFocused()
  await expect(hits(an.page), 'kết quả còn đó').toHaveCount(45)
  expect(an.page.url()).not.toMatch(/nan/i)

  await searchBox(an.page).fill('hoi an')
  await expect(hits(an.page)).toHaveCount(1)
  const left = await api(
    an.page,
    'DELETE',
    `/api/conversations/${made.body.id}/members/${await userId(an.page)}`,
  )
  expect(left.status).toBeLessThan(300)
  await hits(an.page).click()
  await expect(unseeable(an.page)).toBeVisible()
  await expect(hits(an.page)).toHaveCount(1)
})

test('TC-037 và TC-042 tìm chỉ bằng bàn phím, năm bề rộng không cuộn ngang', async ({
  page,
  browser,
}) => {
  test.setTimeout(300_000)
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await chatFromFriends(binh, an)
  await patiently(binh.page, path, `tìm ${'dài'.repeat(300)}`)
  await patiently(binh.page, path, 'tìm thấy rồi')
  await searchable(an.page, 'tim thay')
  const reach = async (target: Locator, key: 'Tab' | 'Shift+Tab' = 'Tab') => {
    await expect(target).toBeVisible()
    const here = () => target.evaluate((it) => it === document.activeElement)
    for (let i = 0; i < 40 && !(await here()); i++) await an.page.keyboard.press(key)
    await expect(target).toBeFocused()
  }

  await an.page.setViewportSize({ width: 390, height: 600 })
  await an.page.goto('/messages')
  await reach(searchBox(an.page))
  await an.page.keyboard.type('tim thay')
  await expect(hits(an.page)).toHaveCount(1)
  await reach(hits(an.page))
  await an.page.keyboard.press('Enter')
  await expect(region(an.page).locator('[data-seq="2"]')).toBeFocused()
  await reach(an.page.getByRole('button', { name: 'Quay lại' }), 'Shift+Tab')
  await an.page.keyboard.press('Enter')
  await expect(hits(an.page), 'kết quả còn sau khi quay lại').toHaveCount(1)
  await reach(hits(an.page))
  await an.page.keyboard.press('Escape')
  await expect(list(an.page)).toBeVisible()
  await expect(searchBox(an.page)).toBeFocused()

  await reach(row(an.page, binh.name))
  await an.page.keyboard.press('Enter')
  await reach(an.page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' }))
  await an.page.keyboard.press('Enter')
  await reach(an.page.getByRole('button', { name: 'Tìm trong cuộc trò chuyện' }))
  await an.page.keyboard.press('Enter')
  await expect(searchBox(an.page)).toBeFocused()
  await expect(an.page.getByText(/^Đang tìm trong/)).toContainText(binh.name)
  await an.page.keyboard.press('Escape')
  await an.page.keyboard.press('Escape')
  await expect(composer(an.page)).toBeVisible()

  await an.page.setViewportSize({ width: 1366, height: 800 })
  await an.page.getByRole('button', { name: 'Tìm trong cuộc trò chuyện' }).click()
  await searchBox(an.page).fill('tìm')
  await expect(hits(an.page)).toHaveCount(2)
  for (const width of [390, 900, 1366, 1920, 2560]) {
    await an.page.setViewportSize({ width, height: 800 })
    // Đang tìm thì ở 390 kết quả nằm trước, khung chat ở sau.
    await expect(hits(an.page).first()).toBeVisible()
    expect(
      await an.page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
      `${width}: cuộn ngang trang`,
    ).toBeLessThanOrEqual(0)
    expect(
      await found(an.page).evaluate((it) => {
        const box = it.parentElement!
        return box.scrollWidth - box.clientWidth
      }),
      `${width}: cuộn ngang trong kết quả`,
    ).toBeLessThanOrEqual(0)
    if (width === 390) await hits(an.page).first().click()
  }
})

test('TC-009 tìm trong tin nhắn đang ngừng: còn cuộc trùng tên, Thử lại thì ra tin', async ({
  page,
  browser,
}) => {
  const [an, binh] = await friends(page, browser)
  const path = await chatFromProfile(an, binh)
  await patiently(an.page, path, 'chào binh nhé')
  await searchable(an.page, 'chao binh')

  const searchUrl = /\/api\/conversations\/search$/
  await an.page.route(searchUrl, async (route) => {
    const answer = await route.fetch()
    await route.fulfill({
      response: answer,
      json: {
        ...(await answer.json()),
        messages: [],
        nextCursor: null,
        messagesUnavailable: true,
      },
    })
  })
  await an.page.goto('/messages')
  await searchBox(an.page).fill('binh')
  const notice = an.page.getByText('Tạm thời chưa tìm được trong tin nhắn', { exact: true })
  const retry = an.page.getByRole('button', { name: 'Thử lại' })
  await expect(notice).toBeVisible()
  await expect(hits(an.page)).toHaveCount(1)
  await expect(hits(an.page)).toContainText(binh.name)
  await expect(an.page.getByText('Không tìm thấy kết quả.')).toHaveCount(0)
  for (const width of [390, 900, 1366, 1920, 2560]) {
    await an.page.setViewportSize({ width, height: 800 })
    await expect(retry).toBeVisible()
    expect(
      await an.page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
      `${width}: cuộn ngang trang`,
    ).toBeLessThanOrEqual(0)
    expect(
      await found(an.page).evaluate((it) => {
        const box = it.parentElement!
        return box.scrollWidth - box.clientWidth
      }),
      `${width}: cuộn ngang trong kết quả`,
    ).toBeLessThanOrEqual(0)
  }

  await an.page.unroute(searchUrl)
  await retry.click()
  await expect(hits(an.page)).toHaveCount(2)
  await expect(hits(an.page).last()).toContainText('chào binh nhé')
  await expect(notice).toHaveCount(0)
})
