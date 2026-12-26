import { expect, test, type Locator, type Page } from '@playwright/test'
import { account } from './people'
import { numbered } from './pictures'
import { bell, card, opener, publish } from './posts'

/** Quy tắc UI trong CONSTRAINTS.md: thích ứng theo cửa sổ, không vỡ layout. */
const SIZES = [
  [390, 844],
  [900, 1000],
  [1280, 600],
  [1366, 650],
  [1920, 950],
  [2560, 1300],
] as const

/* Phông đóng gói trong dự án: không trang nào, kể cả trang Keycloak, được gọi ra ngoài. */
const outside: string[] = []
test.beforeEach(({ page }) => {
  outside.length = 0
  page.on('request', (request) => {
    const url = new URL(request.url())
    if (url.protocol.startsWith('http') && url.hostname !== 'localhost') outside.push(url.href)
  })
})
test.afterEach(() => expect(outside, 'request ra ngoài localhost').toEqual([]))

/** Trạng thái các phông của trang đang mở. */
async function fontStatuses(page: Page) {
  return page.evaluate(async () => {
    await document.fonts.ready
    return [...document.fonts].map((font) => font.status)
  })
}

/** Đo màn đang mở ở mọi kích thước. Màn thêm mới thì gọi hàm này.
 *  `scrolls`: danh sách và hồ sơ công khai dài theo dữ liệu nên được cuộn dọc. */
async function expectAdaptive(page: Page, screen: string, scrolls = false) {
  for (const [width, height] of SIZES) {
    await page.setViewportSize({ width, height })
    const overflow = await page.evaluate(() => ({
      x: document.documentElement.scrollWidth - innerWidth,
      y: document.documentElement.scrollHeight - innerHeight,
    }))
    const where = `${screen} ở ${width}x${height}`
    expect(overflow.x, `${where}: cuộn ngang`).toBeLessThanOrEqual(0)
    // Màn hẹp xếp một cột nên được cuộn dọc.
    if (width >= 1280 && !scrolls) expect(overflow.y, `${where}: cuộn dọc`).toBeLessThanOrEqual(0)
  }
}

test('mọi màn hình thích ứng theo cửa sổ', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('button', { name: 'Đăng nhập' })).toBeVisible()
  await expectAdaptive(page, 'trang chủ')
  expect(await fontStatuses(page), 'phông ở trang chủ').toContain('loaded')
  expect(await fontStatuses(page), 'phông ở trang chủ').not.toContain('error')

  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.locator('#username')).toBeVisible()
  await expectAdaptive(page, 'đăng nhập')
  expect(await fontStatuses(page), 'phông ở đăng nhập').toContain('loaded')
  expect(await fontStatuses(page), 'phông ở đăng nhập').not.toContain('error')

  await page.getByRole('link', { name: 'Quên mật khẩu?' }).click()
  await expect(page.locator('#username')).toBeVisible()
  await expectAdaptive(page, 'quên mật khẩu')

  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await expect(page.locator('#email')).toBeVisible()
  await expectAdaptive(page, 'đăng ký')

  await page.locator('#email').fill(`adaptive-${Date.now()}@example.test`)
  for (const [id, value] of [
    ['password', 'matkhau123'],
    ['password-confirm', 'matkhau123'],
    ['firstName', 'An'],
    ['lastName', 'Nguyen'],
  ]) {
    await page.locator(`#${id}`).fill(value)
  }
  await page.locator('[type=submit]').click()
  await account(page).click()
  await expect(page.getByRole('button', { name: 'Lưu hồ sơ' })).toBeVisible()
  await expectAdaptive(page, 'hồ sơ')

  await page.getByRole('link', { name: 'Sở thích và ngân sách' }).click()
  await expect(page.getByRole('button', { name: 'Lưu sở thích' })).toBeVisible()
  await expectAdaptive(page, 'sở thích')

  await account(page).click()
  await page.getByRole('link', { name: 'Quyền dữ liệu cho AI' }).click()
  await expect(page.getByRole('checkbox', { name: /Ngân sách/ })).toBeVisible()
  await expectAdaptive(page, 'quyền AI')

  await account(page).click()
  await page.getByRole('link', { name: 'Lịch sử' }).click()
  await expect(page.getByRole('heading', { name: 'Lịch sử hoạt động' })).toBeVisible()
  await expectAdaptive(page, 'lịch sử')

  await page
    .getByRole('navigation', { name: 'Chính' })
    .getByRole('link', { name: 'Bạn bè' })
    .click()
  await expect(page.getByText('Chưa có lời mời nào')).toBeVisible()
  // Công tắc trạng thái online nằm trong menu trái, hàng chip ở màn hẹp.
  const presence = page.getByRole('switch', { name: 'Hiện khi tôi đang online' })
  await expect(presence).toBeVisible()
  await expectAdaptive(page, 'lời mời kết bạn')
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(presence).toBeInViewport({ ratio: 1 })

  for (const list of ['Tất cả bạn bè', 'Đang theo dõi', 'Người theo dõi']) {
    await page.getByRole('link', { name: list }).click()
    await expect(page.getByRole('link', { name: 'Tìm bạn bè' })).toBeVisible()
    await expectAdaptive(page, list)
  }

  await page.getByRole('link', { name: 'Đã chặn' }).click()
  await expect(page.getByText('Bạn chưa chặn ai')).toBeVisible()
  await expectAdaptive(page, 'đã chặn')

  await page.getByRole('link', { name: 'Tìm người quen' }).click()
  await expect(page.getByText('Bạn muốn tìm ai?')).toBeVisible()
  await expectAdaptive(page, 'tìm người')

  await page.goto('/search')
  await expect(page.getByText('Bạn muốn tìm gì?')).toBeVisible()
  await expectAdaptive(page, 'tìm kiếm')
  await page.goto(`/search#q=${'khongcoai'.repeat(6)}`)
  await expect(page.getByRole('heading', { name: /^Kết quả cho/ })).toBeVisible()
  await expectAdaptive(page, 'kết quả tìm', true)

  await page.goto('/notifications')
  await expect(page.getByText('Chưa có thông báo nào')).toBeVisible()
  await expectAdaptive(page, 'thông báo')

  await page.goto('/friends/sent')
  await expect(page.getByText('Bạn chưa mời ai')).toBeVisible()
  await expectAdaptive(page, 'lời mời đã gửi, chưa có')
  await page.goto(`/hashtag/trong${Date.now()}`)
  await expect(page.getByText('Chưa có bài nào để xem')).toBeVisible()
  await expectAdaptive(page, 'hashtag chưa có bài')
  await page.goto('/posts/00000000-0000-4000-8000-000000000000')
  await expect(page.getByText('Bài viết không còn xem được')).toBeVisible()
  await expectAdaptive(page, 'bài không còn')

  // Menu trái có ở mọi trang của khung: dải biểu tượng ở màn vừa, đủ chữ ở màn rộng.
  const menu = page.getByRole('navigation', { name: 'Lối tắt' })
  for (const path of ['/notifications', '/preferences', '/profile', '/activity', '/ai-consent']) {
    await page.goto(path)
    for (const [width, shown] of [
      [390, false],
      [900, true],
      [1366, true],
    ] as const) {
      await page.setViewportSize({ width, height: 800 })
      await expect(menu, `menu ở ${path}, ${width}px`).toBeVisible({ visible: shown })
    }
  }

  await page.getByRole('link', { name: 'Voyager' }).click()
  await expect(page.getByRole('heading', { name: 'Bảng tin' })).toBeVisible()
  // N4: người mới cũng có bài công khai của người khác trong bảng tin, nên trang được cuộn dọc.
  await expectAdaptive(page, 'trang chủ khi đã đăng nhập', true)
})

/** Khung chat không cuộn cả trang, ô soạn luôn nằm trong cửa sổ, kể cả khi cao 600. */
async function expectChat(page: Page, screen: string) {
  await expectAdaptive(page, screen)
  for (const [width, height] of [...SIZES, [390, 600], [900, 600]] as const) {
    await page.setViewportSize({ width, height })
    const where = `${screen} ở ${width}x${height}`
    const over = await page.evaluate(() => document.documentElement.scrollHeight - innerHeight)
    expect(over, `${where}: cả trang cuộn`).toBeLessThanOrEqual(0)
    await expect(page.getByRole('textbox', { name: 'Tin nhắn' }), where).toBeInViewport({
      ratio: 1,
    })
    expect(await cutOff(page), `${where}: tin bị cắt ngang`).toBe(0)
  }
}

/** Khung tin có overflow-x-hidden nên chữ tràn không làm trang cuộn ngang: phải đo trong khung.
 *  Trả về số chỗ (khung, bong bóng, trích dẫn, nút của tin) có nội dung rộng hơn chỗ chứa. */
function cutOff(page: Page) {
  return page.getByRole('region', { name: 'Nội dung cuộc trò chuyện' }).evaluate((box) => {
    const area = box.getBoundingClientRect()
    return [box, ...box.querySelectorAll('[data-anchor], [data-actions], li button')].filter(
      (it) => {
        const own = it.getBoundingClientRect()
        return (
          it.scrollWidth > it.clientWidth ||
          own.left < area.left - 0.5 ||
          own.right > area.right + 0.5
        )
      },
    ).length
  })
}

/** Đăng ký một người tên rất dài, không dấu cách; trả về @username. */
async function registerNamed(page: Page, firstName: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page
    .locator('#email')
    .fill(`dai-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`)
  for (const [id, value] of [
    ['password', 'matkhau123'],
    ['password-confirm', 'matkhau123'],
    ['firstName', firstName],
    ['lastName', 'Nguyen'],
  ]) {
    await page.locator(`#${id}`).fill(value)
  }
  await page.locator('[type=submit]').click()
  await page.getByRole('link', { name: `${firstName} Nguyen` }).click()
  return (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
}

/** Ở màn hẹp, tên cạnh các nút phải còn đọc được (nút xuống dòng). */
async function expectReadableName(page: Page, name: string) {
  await page.setViewportSize({ width: 390, height: 844 })
  const box = await page.getByRole('main').getByText(name, { exact: true }).first().boundingBox()
  expect(box!.width, `bề rộng tên ${name} ở 390px`).toBeGreaterThanOrEqual(120)
}

test('hồ sơ công khai và các danh sách có người tên dài', async ({ page, browser }) => {
  test.setTimeout(240_000)
  const myName = `Toi${'o'.repeat(36)}`
  const longName = `Ban${'a'.repeat(36)}`
  const sentName = `Moi${'i'.repeat(36)}`
  const full = `${longName} Nguyen`
  const me = await registerNamed(page, myName)
  const friend = await (await browser.newContext()).newPage()
  const friendName = await registerNamed(friend, longName)
  const third = await (await browser.newContext()).newPage()
  const thirdName = await registerNamed(third, sentName)

  const invite = async (tab: Page, username: string) => {
    await tab.goto(`/u/${username}`)
    await tab.getByRole('button', { name: 'Kết bạn' }).click()
    await expect(tab.getByRole('button', { name: 'Huỷ lời mời' })).toBeVisible()
  }
  await invite(friend, me)
  await invite(page, thirdName)

  await page.goto('/friends')
  await expect(page.getByRole('button', { name: `Chấp nhận ${full}` })).toBeVisible()
  await expectAdaptive(page, 'lời mời có người', true)
  await page.goto('/friends/sent')
  await expect(page.getByRole('button', { name: `Huỷ lời mời ${sentName} Nguyen` })).toBeVisible()
  await expectAdaptive(page, 'lời mời đã gửi', true)

  await page.goto('/friends')
  await page.getByRole('button', { name: `Chấp nhận ${full}` }).click()
  await expect(page.getByRole('button', { name: `Bạn bè ${full}` })).toBeVisible()

  for (const [path, screen] of [
    ['/friends/all', 'tất cả bạn bè'],
    ['/friends/following', 'đang theo dõi'],
    ['/friends/followers', 'người theo dõi'],
    [`/u/${friendName}`, 'hồ sơ công khai đầy đủ'],
    [`/u/${friendName}/about`, 'tab giới thiệu'],
    [`/u/${friendName}/friends`, 'tab bạn bè'],
    [`/u/${friendName}/followers`, 'tab người theo dõi'],
    [`/u/${friendName}/following`, 'tab đang theo dõi'],
  ]) {
    await page.goto(path)
    await expect(
      page
        .getByRole('main')
        .getByText(/Nguyen/)
        .first(),
    ).toBeVisible()
    await expectAdaptive(page, screen, true)
  }

  await page.goto('/messages')
  await expect(page.getByRole('link', { name: 'Đến danh sách bạn bè' })).toBeVisible()
  await expectAdaptive(page, 'tin nhắn chưa chọn cuộc')
  await page.goto('/friends/all')
  await page.getByRole('button', { name: `Nhắn tin ${full}` }).click()
  const box = page.getByRole('textbox', { name: 'Tin nhắn' })
  await expect(page.getByText('Hãy gửi lời chào đầu tiên.')).toBeVisible()
  await expectChat(page, 'cuộc trò chuyện trống')
  for (const text of ['k'.repeat(2000), 'một câu dài '.repeat(60), 'مرحبا\nxuống dòng']) {
    await box.fill(text)
    await box.press('Enter')
  }
  await expect(page.getByText('Đang gửi…')).toHaveCount(0)
  await expectChat(page, 'cuộc trò chuyện có tin dài')
  // Trích dẫn của một chuỗi dài không dấu cách, thanh trả lời và nút của tin đang mở.
  const bubbles = page
    .getByRole('region', { name: 'Nội dung cuộc trò chuyện' })
    .locator('[data-seq]')
  const reply = async () => {
    await bubbles.first().focus()
    await page.getByRole('button', { name: 'Trả lời', exact: true }).click()
  }
  await reply()
  await box.fill('đáp')
  await box.press('Enter')
  await expect(page.getByText('Đang gửi…')).toHaveCount(0)
  await expect(page.getByRole('button', { name: /^Tới tin gốc: / })).toBeVisible()
  await reply()
  await expect(page.getByRole('group', { name: /^Đang trả lời/ })).toBeVisible()
  await bubbles.last().focus()
  await expect(page.getByRole('button', { name: 'Thu hồi', exact: true })).toBeVisible()
  await expectChat(page, 'trích dẫn dài, thanh trả lời và nút của tin')
  await page.getByRole('button', { name: 'Bỏ trả lời' }).click()
  await box.fill('dòng\n'.repeat(20))
  await expectChat(page, 'ô soạn nhiều dòng')

  // Danh sách dài, tên dài: dữ liệu giả cho riêng phần này, tạo thật thì cần hàng chục bạn bè.
  const rows = Array.from({ length: 30 }, (_, i) => ({
    id: `00000000-0000-0000-0000-${String(i).padStart(12, '0')}`,
    kind: 'DIRECT',
    name: null,
    peer: {
      userId: `p${i}`,
      username: `p${i}`,
      displayName: `${longName} ${i}`,
      avatar: { url512: null, url128: null },
    },
    lastMessage: {
      seq: 1,
      senderId: `p${i}`,
      kind: 'TEXT',
      text: 'k'.repeat(200),
      sentAt: new Date(Date.now() - i * 3_600_000).toISOString(),
    },
    unread: i % 2 === 0,
    muted: i % 3 === 0,
  }))
  const listUrl = /\/api\/conversations(\?.*)?$/
  await page.route(listUrl, (route) => route.fulfill({ json: { items: rows, nextCursor: null } }))
  await page.goto('/messages')
  const list = page.getByRole('navigation', { name: 'Danh sách tin nhắn' })
  await expect(list.getByRole('link')).toHaveCount(30)
  await expectAdaptive(page, 'danh sách tin nhắn dài')
  await page.setViewportSize({ width: 320, height: 256 })
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
    'danh sách ở 320x256: cuộn ngang',
  ).toBeLessThanOrEqual(0)
  await page.unroute(listUrl)

  await third.goto(`/u/${friendName}/friends`)
  // Người này đang được mời, nên cạnh tên có hai nút.
  await expect(third.getByRole('button', { name: `Chấp nhận ${myName} Nguyen` })).toBeVisible()
  await expectReadableName(third, `${myName} Nguyen`)
  await expectAdaptive(third, 'tab bạn bè của người khác', true)
  await third.goto('/friends')
  await third.goto(`/people?q=${longName}`)
  await expect(third.getByRole('list', { name: 'Kết quả' })).toBeVisible()
  await expectReadableName(third, full)
  await expectAdaptive(third, 'kết quả tìm tên dài', true)
  await third.goto(`/people?q=${'khongcoai'.repeat(6)}`)
  await expect(third.getByRole('heading', { name: /^Kết quả cho/ })).toBeVisible()
  await expectAdaptive(third, 'từ khoá dài', true)

  await page.goto(`/u/${thirdName}`)
  await page.getByRole('button', { name: 'Tuỳ chọn khác' }).click()
  await page.getByRole('button', { name: 'Chặn' }).click()
  await expectAdaptive(page, 'xác nhận chặn', true)
  await page.getByRole('button', { name: 'Chặn', exact: true }).click()
  await expect(page.getByRole('button', { name: `Bỏ chặn ${sentName} Nguyen` })).toBeVisible()
  await expectReadableName(page, `${sentName} Nguyen`)
  await expectAdaptive(page, 'đã chặn có người', true)
})

/** Trong hộp thoại, khung cuộn hay cắt chữ làm trang không cuộn ngang dù nội dung tràn: phải đo
 *  từng khung. Trả về những chỗ rộng hơn chỗ chứa hay thò ra ngoài hộp. */
function spill(dialog: Locator) {
  return dialog.evaluate((box) => {
    const area = box.getBoundingClientRect()
    return [box, ...box.querySelectorAll('*')].flatMap((it) => {
      const own = it.getBoundingClientRect()
      const style = getComputedStyle(it)
      // Bỏ chữ chỉ cho trình đọc màn hình và chữ cắt có dấu ba chấm.
      if (own.width <= 1 || style.textOverflow === 'ellipsis') return []
      const clips = style.overflowX !== 'visible' && it.scrollWidth > it.clientWidth
      const out = own.left < area.left - 0.5 || own.right > area.right + 0.5
      return clips || out ? [`${it.tagName} ${it.className}`.slice(0, 80)] : []
    })
  })
}

/** Đo hộp đang mở ở mọi kích thước; `always` là những thứ luôn phải thấy trọn. */
async function expectDialog(page: Page, dialog: Locator, screen: string, always: Locator[] = []) {
  for (const [width, height] of SIZES) {
    await page.setViewportSize({ width, height })
    const where = `${screen} ở ${width}x${height}`
    // Đo ở đầu hộp, để kết quả không tuỳ vào chỗ đang cuộn từ bước trước.
    await dialog.evaluate((box) =>
      [box, ...box.querySelectorAll('*')].forEach((it) => (it.scrollTop = 0)),
    )
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
      `${where}: cuộn ngang`,
    ).toBeLessThanOrEqual(0)
    await expect.poll(() => spill(dialog), { message: where }).toEqual([])
    for (const it of always) await expect(it, where).toBeInViewport({ ratio: 1 })
  }
}

test('bảng tin, bài, hashtag, hồ sơ và các hộp của bài thích ứng', async ({ page, browser }) => {
  test.setTimeout(240_000)
  const first = `Bai${'i'.repeat(36)}`
  const full = `${first} Nguyen`
  const username = await registerNamed(page, first)
  const mark = `dai${Date.now()}`
  // Thẻ đứng đầu chữ: thẻ bài cắt chữ dài, cuối bài thì không thấy.
  const long = `#${mark}\n${'một câu dài '.repeat(60)}\n${'k'.repeat(300)}`

  // Hộp soạn đầy nhất: chữ dài, chuỗi không dấu cách, 10 ảnh.
  await page.getByRole('link', { name: 'Voyager' }).click()
  await opener(page).click()
  const composer = page.getByRole('dialog', { name: 'Tạo bài viết' })
  await composer.locator('input[type="file"]').setInputFiles(await numbered(page, 10))
  await composer.getByRole('textbox', { name: 'Nội dung bài viết' }).fill(long)
  const publish = composer.getByRole('button', { name: 'Đăng', exact: true })
  await expectDialog(page, composer, 'hộp soạn', [publish])
  await publish.click()
  await expect(composer).toHaveCount(0, { timeout: 60_000 })

  const post = card(page, full, mark)
  await expect(post.getByRole('button', { name: 'Xem ảnh 1 trên 10' })).toBeVisible({
    timeout: 60_000,
  })
  await expectAdaptive(page, 'bảng tin có bài', true)
  const sides = ['Lối tắt', 'Người liên hệ'].map((name) => page.getByRole('navigation', { name }))
  for (const [width, three] of [
    [390, false],
    [1366, true],
    [1920, true],
    [2560, true],
  ] as const) {
    await page.setViewportSize({ width, height: 950 })
    for (const side of sides)
      await expect(side, `ba cột ở ${width}`).toBeVisible({ visible: three })
  }

  await page.setViewportSize({ width: 1366, height: 650 })
  await post.getByRole('button', { name: 'Bình luận', exact: true }).click()
  const box = page.getByRole('dialog', { name: `Bài viết của ${full}` })
  const field = box.getByRole('textbox', { name: 'Viết bình luận' })
  await field.fill(`${'k'.repeat(400)} ${'dài '.repeat(100)}`)
  await box.getByRole('button', { name: 'Gửi bình luận' }).click()
  await expect(box.getByRole('article', { name: `Bình luận của ${full}` })).toBeVisible()
  await expectDialog(page, box, 'hộp bình luận', [field])
  await box.getByRole('button', { name: 'Đóng', exact: true }).click()

  await page.setViewportSize({ width: 1366, height: 650 })
  await post.getByRole('button', { name: 'Chia sẻ', exact: true }).click()
  const choose = page.getByRole('dialog', { name: 'Chia sẻ', exact: true })
  await expectDialog(page, choose, 'hộp chia sẻ')
  await choose.getByRole('button', { name: 'Chia sẻ lên trang của bạn' }).click()
  const share = page.getByRole('dialog', { name: 'Chia sẻ bài viết' })
  await share.getByRole('textbox', { name: 'Nội dung bài viết' }).fill('k'.repeat(300))
  await expectDialog(page, share, 'chia sẻ lên trang', [
    share.getByRole('button', { name: 'Đăng', exact: true }),
  ])
  await share.getByRole('button', { name: 'Đóng', exact: true }).click()
  await page.getByRole('button', { name: 'Bỏ bài' }).click()
  await post.getByRole('button', { name: 'Chia sẻ', exact: true }).click()
  await choose.getByRole('button', { name: 'Gửi trong tin nhắn' }).click()
  const send = page.getByRole('dialog', { name: 'Gửi trong tin nhắn' })
  await expectDialog(page, send, 'chia sẻ vào chat')
  await send.getByRole('button', { name: 'Xong' }).click()

  const address = (await post.locator(`header a[href^="/posts/"]`).getAttribute('href'))!
  for (const [path, screen] of [
    [address, 'trang bài'],
    [`/hashtag/${mark}`, 'trang hashtag'],
    [`/u/${username}`, 'trang cá nhân của mình'],
  ]) {
    await page.goto(path)
    await expect(card(page, full, mark), screen).toBeVisible()
    await expectAdaptive(page, screen, true)
  }
  const other = await (await browser.newContext()).newPage()
  await registerNamed(other, 'Xem')
  await expect(bell(other)).toBeAttached()
  await other.goto(`/u/${username}`)
  await expect(card(other, full, mark)).toBeVisible()
  await expectAdaptive(other, 'hồ sơ công khai có bài', true)
})

test('phông biểu tượng không tải được thì chữ thay thế không đè lên nút khác', async ({ page }) => {
  let blocked = 0
  await page.route(/\.woff2(\?|$)/, (route) => {
    blocked += 1
    return route.abort()
  })
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng ký' }).click()
  await page.locator('#email').fill(`phong-${Date.now()}@example.test`)
  for (const [id, value] of [
    ['password', 'matkhau123'],
    ['password-confirm', 'matkhau123'],
    ['firstName', 'An'],
    ['lastName', 'Nguyen'],
  ]) {
    await page.locator(`#${id}`).fill(value)
  }
  await page.locator('[type=submit]').click()
  await expect(page.getByRole('button', { name: /^Thông báo/ })).toBeVisible()
  for (const width of [900, 1280, 1920]) {
    await page.setViewportSize({ width, height: 720 })
    // trial: chỉ kiểm không có gì đè lên chỗ bấm.
    await account(page).click({ trial: true, timeout: 5_000 })
    await page.getByRole('button', { name: /^Thông báo/ }).click({ trial: true, timeout: 5_000 })
  }
  expect(blocked, 'chưa chặn được file phông nào').toBeGreaterThan(0)
})

test('màn quản trị thích ứng theo cửa sổ', async ({ page }) => {
  test.skip(!process.env.SEED_PASSWORD, 'đặt SEED_PASSWORD như trong infra/.env')
  await page.goto('/')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.locator('#username').fill('superadmin@voyager.test')
  await page.locator('#password').fill(process.env.SEED_PASSWORD!)
  await page.locator('[type=submit]').click()
  await page.getByRole('link', { name: 'Quản trị', exact: true }).click()
  await expect(page.getByRole('listitem').first()).toBeVisible()
  await expectAdaptive(page, 'quản trị')
  await page.setViewportSize({ width: 390, height: 844 })
  await page.screenshot({ path: 'test-results/quan-tri-390.png' })
})

test('thẻ mời, trang tìm, thịnh hành, công tắc và bài đang chờ thích ứng', async ({
  page,
  browser,
}) => {
  test.setTimeout(240_000)
  const mark = `tu${Date.now()}`
  const other = await (await browser.newContext()).newPage()
  const first = `T${mark}${'u'.repeat(24)}`
  const username = await registerNamed(other, first)
  const long = `${'k'.repeat(200)} ${'một câu dài '.repeat(30)}`
  const id = await publish(other, `#${mark} ${mark} ${long}`)

  await registerNamed(page, 'Xem')
  await page.getByRole('link', { name: 'Voyager' }).click()
  await expect(page.getByRole('region', { name: 'Bạn thích đi đâu, làm gì?' })).toBeVisible()
  await expectAdaptive(page, 'bảng tin có thẻ mời', true)

  // Thẻ dài không dấu cách: dữ liệu giả, vì thẻ thật phải chờ lượt đếm vài phút.
  const tags = [
    { tag: `${mark}${'x'.repeat(40)}`, people: 12_345 },
    { tag: mark, people: 3 },
  ]
  const trending = /\/api\/hashtags\/trending$/
  const suggested = /\/api\/search\/hashtags$/
  await page.route(trending, (route) => route.fulfill({ json: { items: tags } }))
  await page.route(suggested, (route) => route.fulfill({ json: { items: tags } }))
  await page.reload()
  await page.setViewportSize({ width: 1366, height: 650 })
  const box = page.getByRole('region', { name: 'Đang thịnh hành' })
  await expect(box.getByRole('link')).toHaveCount(2)
  await expectAdaptive(page, 'bảng tin có hộp thịnh hành', true)

  await page.goto('/search')
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(box.getByRole('link')).toHaveCount(2)
  await expectAdaptive(page, 'trang tìm có hộp thịnh hành', true)

  for (const [tab, label] of [
    ['all', 'Tất cả'],
    ['posts', 'Bài viết'],
    ['people', 'Mọi người'],
    ['tags', 'Hashtag'],
  ]) {
    await page.goto(`/search#${new URLSearchParams({ q: mark, tab })}`)
    await expect(
      page.getByRole('navigation', { name: 'Loại kết quả' }).getByRole('link', { name: label }),
    ).toHaveAttribute('aria-current', 'page')
    if (tab === 'all' || tab === 'posts') {
      await expect(card(page, `${first} Nguyen`, mark)).toBeVisible()
    }
    if (tab === 'all' || tab === 'tags') {
      await expect(
        page.getByRole('region', { name: 'Hashtag' }).getByRole('link').nth(1),
      ).toBeVisible()
    }
    await expectAdaptive(page, `tìm, tab ${label}`, true)
    await page.goto(`/search#${new URLSearchParams({ q: 'khongcoai'.repeat(6), tab })}`)
    await page.unroute(suggested)
    await expect(page.getByRole('main').getByText(/^Không tìm thấy/)).toBeVisible()
    await expectAdaptive(page, `không có kết quả, tab ${label}`, true)
    await page.route(suggested, (route) => route.fulfill({ json: { items: tags } }))
  }
  await page.goto(`/search#${new URLSearchParams({ q: `T${mark}`, tab: 'people' })}`)
  await expect(page.getByRole('list', { name: 'Kết quả' })).toBeVisible()
  await expectAdaptive(page, 'tìm người tên dài', true)

  await page.goto('/preferences')
  await expect(page.getByRole('switch', { name: /^Cá nhân hoá bảng tin/ })).toBeVisible()
  await expectAdaptive(page, 'sở thích có công tắc', true)

  // Ba trạng thái chờ: đổi câu trả lời thật của một bài, không cần tắt service.
  const draft = { text: long, visibility: 'PUBLIC', attachments: [], mentions: [] }
  const read = new RegExp(`/api/posts/${id}$`)
  for (const [publishing, sentence] of [
    [{ state: 'PUBLISHING', draft: null }, 'Mọi người thấy bài sau khi đăng xong.'],
    [{ state: 'CANCELLED', draft: null }, /^Bài này chưa đăng được/],
    [{ state: 'SAVE_FAILED', draft }, /^Chưa lưu được bản sửa/],
  ] as const) {
    await other.route(read, async (route) => {
      const response = await route.fetch()
      await route.fulfill({ response, json: { ...(await response.json()), publishing } })
    })
    await other.goto(`/posts/${id}`)
    await expect(other.getByText(sentence)).toBeVisible()
    await expectAdaptive(other, `bài ${publishing.state} của ${username}`, true)
    await other.unroute(read)
  }
})
