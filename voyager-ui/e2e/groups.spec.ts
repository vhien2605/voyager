import { expect, test, type Browser, type Page } from '@playwright/test'
import { invite, register } from './people'

/** Cần cả stack: gateway, user-service, community-service, notification-service, Keycloak. */
const WIDTHS = [390, 900, 1366, 1920, 2560]
const SOON = { timeout: 2_000 }

interface Person {
  page: Page
  name: string
  first: string
  username: string
}

async function newPerson(browser: Browser, first: string): Promise<Person> {
  const page = await (await browser.newContext()).newPage()
  await register(page, first)
  const username = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  return { page, first, name: `${first} Nguyen`, username }
}

async function befriend(a: Person, b: Person) {
  await invite(a.page, b.username)
  await b.page.goto(`/u/${a.username}`)
  await b.page.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(b.page.getByRole('button', { name: 'Bạn bè', exact: true })).toBeVisible()
}

const composer = (page: Page) => page.getByRole('textbox', { name: 'Tin nhắn' })
const region = (page: Page) => page.getByRole('region', { name: 'Nội dung cuộc trò chuyện' })
const list = (page: Page) => page.getByRole('navigation', { name: 'Danh sách tin nhắn' })
const row = (page: Page, name: string) => list(page).getByRole('link', { name: new RegExp(name) })
const panel = (page: Page) => page.getByRole('complementary', { name: 'Thông tin' })
const dialog = (page: Page) => page.getByRole('dialog')
const system = (page: Page) => region(page).locator('[data-system]')
/** Câu của dòng hệ thống có ký tự cách ly quanh tên. */
const sentence = (text: string) =>
  new RegExp(
    text
      .split(/(\{[^}]*\})/)
      .map((part) =>
        part.startsWith('{')
          ? `\u2068${part.slice(1, -1)}\u2069`
          : part.replace(/[.*+?^$()|[\]\\]/g, '\\$&'),
      )
      .join(''),
  )
/** Những chỗ ghi người này đã xem. */
const seenBy = (page: Page, name: string) =>
  region(page)
    .locator('.sr-only')
    .filter({ hasText: /^Đã xem:/ })
    .filter({ hasText: name })
/** Dòng tin có đúng bong bóng này. */
const line = (page: Page, text: string) =>
  region(page)
    .getByRole('listitem')
    .filter({ has: page.locator('[data-anchor]').getByText(text, { exact: true }) })

async function write(page: Page, text: string) {
  await composer(page).fill(text)
  await composer(page).press('Enter')
  await expect(line(page, text)).toBeVisible()
}

/** Hẹp hơn 85rem thì bảng mở bằng nút. */
async function openPanel(page: Page) {
  const button = page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
  if (await button.isVisible()) await button.click()
  await expect(panel(page)).toBeVisible()
}

async function createGroup(owner: Person, name: string, members: Person[]) {
  await owner.page.goto('/messages')
  await owner.page.getByRole('button', { name: 'Tạo nhóm' }).first().click()
  await dialog(owner.page).getByRole('textbox', { name: 'Tên nhóm' }).fill(name)
  for (const it of members) {
    await dialog(owner.page)
      .getByRole('checkbox', { name: new RegExp(it.name) })
      .check()
  }
  await dialog(owner.page).getByRole('button', { name: 'Tạo nhóm' }).click()
  await expect(composer(owner.page)).toBeFocused()
  return new URL(owner.page.url()).pathname
}

test('TC-029 nhóm bốn người: tạo, xem, thêm, xoá, chặn nhau, quyền', async ({ browser }) => {
  test.setTimeout(600_000)
  const an = await newPerson(browser, 'An')
  const binh = await newPerson(browser, 'Binh')
  const chi = await newPerson(browser, 'Chi')
  const dung = await newPerson(browser, 'Dung')
  await befriend(an, binh)
  await befriend(an, chi)
  await befriend(binh, dung)

  await binh.page.goto('/messages')
  await chi.page.goto('/messages')
  const path = await createGroup(an, 'Da Nang', [binh, chi])
  for (const it of [binh, chi]) {
    await expect(row(it.page, 'Da Nang')).toContainText(
      sentence(`{${an.name}} đã tạo nhóm “{Da Nang}”`),
      SOON,
    )
    await row(it.page, 'Da Nang').click()
    await expect(it.page.getByText('3 thành viên')).toBeVisible()
  }

  await write(an.page, 'chao ca nhom')
  for (const it of [binh, chi]) {
    await expect(line(it.page, 'chao ca nhom')).toBeVisible(SOON)
    await expect(line(it.page, 'chao ca nhom').locator('[data-sender]')).toHaveText(an.name)
  }
  await expect(line(an.page, 'chao ca nhom')).toContainText(`Đã xem: ${binh.name}, ${chi.name}`)

  // Thành viên thêm bạn của mình; lời nhắc đứng trước nút.
  await openPanel(binh.page)
  await expect(panel(binh.page).getByRole('button', { name: 'Đổi tên' })).toHaveCount(0)
  await expect(panel(binh.page).getByRole('button', { name: /^Xoá .* khỏi nhóm$/ })).toHaveCount(0)
  await panel(binh.page).getByRole('button', { name: 'Thêm người' }).click()
  await expect(dialog(binh.page).getByText('Người mới sẽ đọc được toàn bộ')).toBeVisible()
  await expect(dialog(binh.page).getByRole('checkbox', { name: new RegExp(an.name) })).toHaveCount(
    0,
  )
  await dialog(binh.page)
    .getByRole('checkbox', { name: new RegExp(dung.name) })
    .check()
  await dialog(binh.page).getByRole('button', { name: 'Thêm', exact: true }).click()
  await expect(system(an.page).last()).toHaveText(
    sentence(`{${binh.name}} đã thêm {${dung.name}}`),
    SOON,
  )
  // Người mới chưa mở nhóm thì không hiện là đã xem.
  await expect(seenBy(an.page, dung.name)).toHaveCount(0)

  await dung.page.goto(path)
  await expect(line(dung.page, 'chao ca nhom')).toBeVisible()
  await expect(seenBy(an.page, dung.name)).toHaveCount(1, SOON)

  // Xoá Chi đang mở nhóm.
  await openPanel(an.page)
  await panel(an.page)
    .getByRole('button', { name: `Xoá ${chi.name} khỏi nhóm` })
    .click()
  await dialog(an.page).getByRole('button', { name: 'Xoá khỏi nhóm' }).click()
  await expect(chi.page).toHaveURL(/\/messages$/, SOON)
  await expect(chi.page.getByText(/Bạn không còn ở trong nhóm/)).toBeVisible()
  await expect(row(chi.page, 'Da Nang')).toHaveCount(0)
  // Hẹp hơn 85rem bảng đang mở che khung chat: đóng rồi mới xem.
  await panel(an.page).getByRole('button', { name: 'Đóng thông tin' }).click()
  await expect(system(an.page).last()).toHaveText(
    sentence(`Bạn đã xoá {${chi.name}} khỏi nhóm`),
    SOON,
  )
  await expect(seenBy(an.page, chi.name)).toHaveCount(0)

  // An và Dung chặn nhau: vẫn đọc tin của nhau trong nhóm, không xem được hồ sơ, không chấm online.
  await an.page.goto(`/u/${dung.username}`)
  await an.page.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
  await an.page.getByRole('button', { name: 'Chặn' }).click()
  await an.page.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(an.page.getByRole('heading', { name: 'Đã chặn (1)' })).toBeVisible()
  await an.page.goto(path)
  await dung.page.reload()
  await write(an.page, 'tu An')
  await write(dung.page, 'tu Dung')
  await expect(line(dung.page, 'tu An')).toBeVisible(SOON)
  await expect(line(an.page, 'tu Dung')).toBeVisible(SOON)
  for (const [me, other] of [
    [an, dung],
    [dung, an],
  ]) {
    await openPanel(me.page)
    const member = panel(me.page).getByRole('listitem').filter({ hasText: other.name })
    await expect(member).toBeVisible()
    await expect(member.getByRole('img', { name: 'Đang online' })).toHaveCount(0)
    await me.page.goto(`/u/${other.username}`)
    await expect(me.page.getByRole('alert')).toContainText('Không tìm thấy')
  }
})

async function noSideScroll(page: Page, screen: string) {
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
    `${screen}: cuộn ngang trang`,
  ).toBeLessThanOrEqual(0)
  for (const box of [dialog(page), panel(page), region(page)]) {
    if (!(await box.isVisible())) continue
    expect(
      await box.evaluate((it) => it.scrollWidth - it.clientWidth),
      `${screen}: cuộn ngang trong khung`,
    ).toBeLessThanOrEqual(0)
  }
}

/** Mở bảng và hộp thoại chỉ bằng bàn phím. */
async function press(page: Page, button: ReturnType<Page['getByRole']>) {
  await button.focus()
  await page.keyboard.press('Enter')
}

async function openPanelByKeyboard(page: Page) {
  const button = page.getByRole('button', { name: 'Thông tin cuộc trò chuyện' })
  const narrow = await button.isVisible()
  if (narrow) await press(page, button)
  await expect(panel(page)).toBeVisible()
  return narrow
}

test('TC-037 và TC-042 nhóm chỉ bằng bàn phím ở năm bề rộng', async ({ browser }) => {
  test.setTimeout(600_000)
  const an = await newPerson(browser, 'An')
  const binh = await newPerson(browser, 'Binh')
  const chi = await newPerson(browser, 'Chi')
  const dung = await newPerson(browser, 'Dung')
  for (const it of [binh, chi, dung]) await befriend(an, it)
  const page = an.page

  for (const width of WIDTHS) {
    await page.setViewportSize({ width, height: 600 })
    await page.goto('/messages')
    // Chờ danh sách về (An rời hết nhóm nên lượt nào cũng trống), kẻo nút biến mất trước khi Enter.
    await expect(page.getByText('Bạn chưa có cuộc trò chuyện nào')).toBeVisible()
    const create = page.getByRole('button', { name: 'Tạo nhóm' }).first()
    await press(page, create)
    await expect(dialog(page).getByRole('textbox', { name: 'Tên nhóm' })).toBeFocused()
    await noSideScroll(page, `hộp tạo nhóm ở ${width}`)
    await page.keyboard.press('Escape')
    await expect(dialog(page)).toHaveCount(0)
    await expect(create).toBeFocused()

    await press(page, create)
    const name = `Nhom ${width} ${'dai '.repeat(8)}`.slice(0, 50).trim()
    await page.keyboard.type(name)
    for (const it of [binh, chi]) {
      await dialog(page)
        .getByRole('checkbox', { name: new RegExp(it.name) })
        .focus()
      await page.keyboard.press('Space')
    }
    await noSideScroll(page, `hộp đã chọn người ở ${width}`)
    const submit = dialog(page).getByRole('button', { name: 'Tạo nhóm' })
    await expect(submit).toBeInViewport({ ratio: 1 })
    await press(page, submit)
    await expect(composer(page)).toBeFocused()
    await page.keyboard.type('chao')
    await page.keyboard.press('Enter')
    await expect(line(page, 'chao')).toBeVisible()
    await expect(composer(page)).toBeInViewport({ ratio: 1 })
    await noSideScroll(page, `khung nhóm ở ${width}`)

    // TC-042: số cột, tin của mình bên phải, không có nút của chức năng chưa làm.
    const columns = [list(page), region(page), panel(page)]
    const shown = await Promise.all(columns.map((it) => it.isVisible()))
    expect(shown.filter(Boolean).length, `số cột ở ${width}`).toBe(
      width < 768 ? 1 : width < 1360 ? 2 : 3,
    )
    const box = (await line(page, 'chao').locator('[data-anchor]').boundingBox())!
    const frame = (await region(page).boundingBox())!
    expect(box.x + box.width / 2).toBeGreaterThan(frame.x + frame.width / 2)
    await expect(page.getByRole('button', { name: /gọi|cảm xúc|nhãn dán/i })).toHaveCount(0)

    // Thêm người.
    await openPanelByKeyboard(page)
    await noSideScroll(page, `bảng ở ${width}`)
    const add = panel(page).getByRole('button', { name: 'Thêm người' })
    await press(page, add)
    await dialog(page)
      .getByRole('checkbox', { name: new RegExp(dung.name) })
      .focus()
    await page.keyboard.press('Space')
    await noSideScroll(page, `hộp thêm người ở ${width}`)
    await press(page, dialog(page).getByRole('button', { name: 'Thêm', exact: true }))
    await expect(dialog(page)).toHaveCount(0)
    await expect(add).toBeFocused()
    await expect(panel(page).getByRole('listitem').filter({ hasText: dung.name })).toBeVisible()

    // Đổi tên.
    const rename = panel(page).getByRole('button', { name: 'Đổi tên' })
    await press(page, rename)
    await page.keyboard.press('Escape')
    await expect(rename).toBeFocused()

    // Xoá người: tiêu điểm về bảng.
    await press(page, panel(page).getByRole('button', { name: `Xoá ${dung.name} khỏi nhóm` }))
    await expect(dialog(page).getByRole('button', { name: 'Huỷ' })).toBeFocused()
    await noSideScroll(page, `hộp xoá ở ${width}`)
    await press(page, dialog(page).getByRole('button', { name: 'Xoá khỏi nhóm' }))
    await expect(dialog(page)).toHaveCount(0)
    await expect(panel(page)).toBeFocused()

    // Rời nhóm: Esc đóng hộp thoại, rồi rời thật.
    const leave = panel(page).getByRole('button', { name: 'Rời nhóm' })
    await press(page, leave)
    await expect(dialog(page)).toContainText('sẽ là quản trị viên nhóm mới')
    await page.keyboard.press('Escape')
    await expect(leave).toBeFocused()
    await press(page, leave)
    await press(page, dialog(page).getByRole('button', { name: 'Rời nhóm' }))
    await expect(page).toHaveURL(/\/messages$/)
    await expect(page.getByText(/Bạn đã rời nhóm/)).toBeFocused()
    await noSideScroll(page, `sau khi rời ở ${width}`)
  }
})
