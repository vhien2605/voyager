import { expect, type Browser, type Locator, type Page } from '@playwright/test'
import { invite, login, register } from './people'

/* Phần dùng chung của các test bài viết. */

export interface Person {
  page: Page
  email: string
  name: string
  username: string
}

export const newTab = async (browser: Browser) => (await browser.newContext()).newPage()

export async function newPerson(browser: Browser, first: string): Promise<Person> {
  const page = await newTab(browser)
  const email = await register(page, first)
  const username = (await page.getByText(/^@user_/).textContent())!.trim().slice(1)
  return { page, email, name: `${first} Nguyen`, username }
}

export async function befriend(a: Person, b: Person) {
  await invite(a.page, b.username)
  await b.page.goto(`/u/${a.username}`)
  await b.page.getByRole('button', { name: 'Chấp nhận' }).click()
  await expect(b.page.getByRole('button', { name: 'Bạn bè', exact: true })).toBeVisible()
}

/** Người vừa đăng ký được cấp vai trò MODERATOR qua API quản trị của Keycloak, rồi đăng nhập lại
 *  ở phiên mới để token mang vai trò đó. */
export async function newModerator(browser: Browser): Promise<Page> {
  const password = process.env.KEYCLOAK_ADMIN_PASSWORD
  expect(password, 'đặt KEYCLOAK_ADMIN_PASSWORD như trong infra/.env').toBeTruthy()
  const { email, page } = await newPerson(browser, 'Duyet')
  await page.context().close()

  const fresh = await newTab(browser)
  const keycloak = 'http://localhost:8180'
  const answer = await fresh.request.post(
    `${keycloak}/realms/master/protocol/openid-connect/token`,
    {
      form: {
        grant_type: 'password',
        client_id: 'admin-cli',
        username: 'admin',
        password: password!,
      },
    },
  )
  expect(answer.ok(), 'đăng nhập admin Keycloak').toBe(true)
  const headers = { Authorization: `Bearer ${(await answer.json()).access_token}` }
  const realm = `${keycloak}/admin/realms/voyager`
  const [user] = await (
    await fresh.request.get(`${realm}/users`, { headers, params: { email, exact: true } })
  ).json()
  const role = await (await fresh.request.get(`${realm}/roles/MODERATOR`, { headers })).json()
  const granted = await fresh.request.post(`${realm}/users/${user.id}/role-mappings/realm`, {
    headers,
    data: [role],
  })
  expect(granted.status(), 'cấp vai trò MODERATOR').toBe(204)
  await login(fresh, email)
  return fresh
}

/** Gọi thẳng API bằng phiên của tab: chuẩn bị dữ liệu và làm việc cần đo giờ. */
export async function api<T = { id: string }>(
  page: Page,
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  body?: object,
): Promise<T> {
  const answer = await page.evaluate(
    async ({ method, path, body }) => {
      const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
      const token = JSON.parse(sessionStorage.getItem(key)!).access_token
      const response = await fetch(`/api${path}`, {
        method,
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: body && JSON.stringify(body),
      })
      const text = await response.text()
      return { status: response.status, data: text ? JSON.parse(text) : null }
    },
    { method, path, body },
  )
  expect(answer.status, `${method} ${path}`).toBeLessThan(300)
  return answer.data as T
}

export const myId = (page: Page) =>
  page.evaluate(() => {
    const key = Object.keys(sessionStorage).find((it) => it.startsWith('oidc.user:'))!
    return JSON.parse(sessionStorage.getItem(key)!).profile.sub as string
  })

/** Bài mới hay bản sửa chỉ hiện với người khác khi đã vào chỉ mục: thường 2 giây, quá 20 giây thì huỷ. */
export const LIVE = { timeout: 25_000 }

/** Chờ bài của chính tab này hiện với người khác (N28, N30). */
export const live = (page: Page, id: string) =>
  expect
    .poll(
      async () => (await api<{ publishing: unknown }>(page, 'GET', `/posts/${id}`)).publishing,
      { ...LIVE, intervals: [200, 300, 500] },
    )
    .toBeNull()

/** Đăng qua API rồi chờ bài hiện; trả mã bài. */
export async function publish(page: Page, text: string, more?: object) {
  const { id } = await api(page, 'POST', '/posts', {
    clientPostId: crypto.randomUUID(),
    text,
    visibility: 'PUBLIC',
    ...more,
  })
  await live(page, id)
  return id
}

export const opener = (page: Page) =>
  page.getByRole('button', { name: /ơi, chuyến đi của bạn thế nào\?$/ })
export const card = (scope: Page | Locator, author: string, text: string) =>
  scope
    .getByRole('article', { name: `Bài viết của ${author}`, exact: true })
    .filter({ hasText: text })
    .first()
export const gone = (page: Page) => page.getByText('Bài viết không còn xem được', { exact: true })
export const bell = (page: Page) => page.getByRole('button', { name: /^Thông báo/ })
export const lines = (page: Page) =>
  page.getByRole('list', { name: 'Danh sách thông báo' }).getByRole('listitem')

export const sideways = (page: Page) =>
  page.evaluate(() => document.documentElement.scrollWidth - innerWidth)
