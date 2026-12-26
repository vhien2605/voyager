// Phần dùng chung của load-social.cjs, load-chat.cjs và load-post.cjs: đăng nhập, gọi API, mở WebSocket, đo thời gian. Không tự chạy.
const { execFileSync } = require('node:child_process')
const { readFileSync } = require('node:fs')
const { loadavg } = require('node:os')
const { monitorEventLoopDelay } = require('node:perf_hooks')
const { ADMIN_PASSWORD, USER_DB_CONTAINER } = process.env

// TRIAL_KC_URL, TRIAL_API_URL chỉ để chạy thử script với máy chủ giả: phải có đủ cả hai và TRIAL=yes.
const { TRIAL, TRIAL_KC_URL, TRIAL_API_URL } = process.env
if ((TRIAL_KC_URL || TRIAL_API_URL) && !(TRIAL === 'yes' && TRIAL_KC_URL && TRIAL_API_URL)) {
  console.error('TRIAL_KC_URL và TRIAL_API_URL phải đi cùng nhau và chỉ dùng với TRIAL=yes.')
  process.exit(2)
}
const KC = TRIAL_KC_URL || process.env.KC_URL || 'http://localhost:8180'
const API = TRIAL_API_URL || process.env.API_URL || 'http://localhost:8080'
const WEB = 'http://localhost:5173'
// Trễ vòng lặp của chính máy đo: quá mức này thì số đo không đáng tin.
const LOOP_LIMIT_MS = 50
const PASSWORD = 'matkhau-tai-1'
const LIMIT_MS = 1000
const LIMIT_ERRORS = 0.01
const sleep = (ms) => new Promise((done) => setTimeout(done, ms))
const sql = (text, container = USER_DB_CONTAINER, db = 'voyager_user') =>
  execFileSync('docker', ['exec', '-i', container, 'psql', '-U', 'voyager', '-d', db, '-v', 'ON_ERROR_STOP=1', '-qAt'], { input: text, encoding: 'utf8' }).trim()

const tokenCall = (realm, form) =>
  fetch(`${KC}/realms/${realm}/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams(form) })
// Token admin sống 60 giây; dùng chung để tạo 1000 tài khoản không phải đăng nhập admin mỗi lần.
let admin = { until: 0 }
function adminToken() {
  if (Date.now() < admin.until) return admin.token
  admin = { until: Date.now() + 30_000, token: tokenCall('master', { grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: ADMIN_PASSWORD }).then(async (r) => (await r.json()).access_token) }
  return admin.token
}
async function kc(method, path, body) {
  const access_token = await adminToken()
  const r = await fetch(`${KC}/admin/realms/voyager${path}`, {
    method,
    headers: { Authorization: `Bearer ${access_token}`, 'Content-Type': 'application/json' },
    body: body && JSON.stringify(body),
  })
  if (!r.ok && r.status !== 409) throw new Error(`${method} ${path} ${r.status}`)
  return r.status === 200 ? r.json() : null
}
async function pool(n, width, work) {
  let next = 0
  await Promise.all(Array.from({ length: width }, async () => { while (next < n) await work(next++) }))
}
const tokens = []
async function call(i, method, path, payload) {
  const start = performance.now()
  let status = 0
  let data
  try {
    const r = await fetch(API + path, {
      method,
      headers: { Authorization: `Bearer ${tokens[i]}`, 'Content-Type': 'application/json' },
      body: payload && JSON.stringify(payload),
      signal: AbortSignal.timeout(15_000),
    })
    // Không có thân (204) hoặc thân không phải JSON thì data trống; thân bị cắt giữa chừng thì cả lời gọi là lỗi.
    data = await r.json().catch((e) => {
      if (!(e instanceof SyntaxError)) throw e
    })
    status = r.status
  } catch { /* status 0: mất kết nối hoặc quá 15 giây */ }
  return { ms: performance.now() - start, status, data }
}

// Mở một kết nối qua gateway bằng vé, như một tab. opened hỏng khi bắt tay không thành.
// Callback chạy đồng bộ trong sự kiện của socket: open(), message(tin, lúc tới), close(mã).
function openSocket(ticket, { open, message, close }) {
  const socket = new WebSocket(`${API.replace('http', 'ws')}/ws?ticket=${encodeURIComponent(ticket)}`, { headers: { Origin: WEB } })
  const slow = setTimeout(() => socket.close(), 15_000)
  const opened = new Promise((done, fail) => {
    socket.onopen = () => {
      clearTimeout(slow)
      open?.()
      done()
    }
    socket.onclose = ({ code }) => {
      clearTimeout(slow)
      close?.(code)
      fail(new Error(`bắt tay ${code}`))
    }
  })
  socket.onmessage = ({ data }) => {
    const at = performance.now()
    message(JSON.parse(data), at)
  }
  return { socket, opened }
}

function quantiles(times) {
  if (!times.length) return 'không có số đo'
  const sorted = [...times].sort((a, b) => a - b)
  const at = (p) => sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))].toFixed(0)
  return `p50=${at(0.5)}ms p95=${at(0.95)}ms p99=${at(0.99)}ms max=${at(1)}ms min=${sorted[0].toFixed(0)}ms`
}
const p95 = (times) => [...times].sort((a, b) => a - b)[Math.min(times.length - 1, Math.floor(times.length * 0.95))]

// Tạo client đăng nhập bằng mật khẩu và count tài khoản <prefix><i>@example.test, token vào tokens[i].
async function accounts(count, prefix, each) {
  const [ui] = await kc('GET', '/clients?clientId=voyager-ui')
  await kc('POST', '/clients', { clientId: 'loadtest', publicClient: true, directAccessGrantsEnabled: true, standardFlowEnabled: false, protocolMappers: (ui.protocolMappers ?? []).map(({ id, ...m }) => m) })
  await kc('PUT', '', { accessTokenLifespan: 3600, ssoSessionIdleTimeout: 7200 })
  await pool(count, 10, async (i) => {
    const email = `${prefix}${i}@example.test`
    await kc('POST', '/users', { username: email, email, firstName: 'Tai', lastName: String(i), emailVerified: true, enabled: true, credentials: [{ type: 'password', value: PASSWORD, temporary: false }] })
    const r = await tokenCall('voyager', { grant_type: 'password', client_id: 'loadtest', username: email, password: PASSWORD, scope: 'openid' })
    tokens[i] = (await r.json()).access_token
    if (!tokens[i]) throw new Error(`đăng nhập người ${i} lỗi ${r.status}`)
    await each(i)
  })
}

// Mỗi người trong số active lặp: nextAction(i) trả [tên, method, path, body, các mã coi là đúng], gọi, nghỉ 3-7 giây.
// Phần tử thứ sáu, nếu có, là hàm gọi thay cho call (link ngoài gateway, hoặc đọc lại mã trả về).
// done nhận kết quả từng lời gọi. apart: tên API thuộc service đang bị khởi động lại; báo riêng, không tính đạt hay không đạt.
async function measure(label, seconds, { active, nextAction, done, apart, limitMs = LIMIT_MS }) {
  const seen = {}
  const end = Date.now() + seconds * 1000
  await Promise.all(Array.from({ length: active }, async (_, i) => {
    await sleep(Math.random() * 5000)
    while (Date.now() < end) {
      const [name, method, path, body, expected, send] = nextAction(i)
      const { ms, status, data } = await (send ? send() : call(i, method, path, body))
      done?.(i, { name, method, path, body, status, data })
      const row = (seen[name] ??= { times: [], bad: {} })
      row.times.push(ms)
      if (!expected.includes(status)) row.bad[status] = (row.bad[status] ?? 0) + 1
      await sleep(3000 + Math.random() * 4000)
    }
  }))
  console.log(label)
  let passed = true
  for (const [name, { times, bad }] of Object.entries(seen)) {
    times.sort((a, b) => a - b)
    const at = (p) => times[Math.min(times.length - 1, Math.floor(times.length * p))].toFixed(0)
    const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
    const ok = times[Math.floor(times.length * 0.95)] <= limitMs && errors < LIMIT_ERRORS
    const separate = apart?.(name)
    passed &&= separate || ok
    console.log(`  ${separate ? 'GIÁN ĐOẠN (không tính đạt)' : ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${name}: n=${times.length} p50=${at(0.5)}ms p95=${at(0.95)}ms p99=${at(0.99)}ms max=${times.at(-1).toFixed(0)}ms lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)}`)
  }
  return passed
}

// Đo trễ vòng lặp của máy đo trong đúng khoảng chạy work.
async function watched(work, limitMs = LOOP_LIMIT_MS) {
  const loop = monitorEventLoopDelay({ resolution: 10 })
  loop.enable()
  const result = await work()
  loop.disable()
  const late = loop.percentile(99) / 1e6
  console.log(`  máy đo: trễ vòng lặp p99=${late.toFixed(1)}ms max=${(loop.max / 1e6).toFixed(1)}ms, load máy 1 phút=${loadavg()[0].toFixed(1)}${late > limitMs ? ' — SỐ ĐO KHÔNG ĐÁNG TIN' : ''}`)
  return { ...result, reliable: late <= limitMs }
}

// Ghi ở đầu và cuối mỗi lần đo: máy đo còn bao nhiêu RAM, đang chạy chế độ nguồn nào.
const freeMB = () => Number(/MemAvailable:\s+(\d+)/.exec(readFileSync('/proc/meminfo', 'utf8'))[1]) / 1024
const powerProfile = () => {
  try { return readFileSync('/sys/firmware/acpi/platform_profile', 'utf8').trim() } catch { return 'không đọc được' }
}

module.exports = { sleep, sql, pool, tokens, call, accounts, measure, watched, openSocket, quantiles, p95 }
Object.assign(module.exports, { API, PASSWORD, kc, tokenCall, freeMB, powerProfile })
