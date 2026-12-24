// Đo tải M16 (NFR-003, NFR-004). Node 22, không cần cài thêm gì.
//   api: 500 người gọi các API mới trong 60 giây (TC-029).
//   burst: 1000 lời mời trong 10 giây, đo tới lúc thông báo được lưu, hai lượt (TC-030).
//   latency: 1000 kết nối WebSocket (500 người × 2 tab), đo tới lúc client nhận tin rồi đo cắt phiên (TC-019, NFR-004, NFR-005).
//   full: 1000 người, 1000 kết nối; hai lượt 500 và hai lượt 1000 người thao tác, rồi một lượt khởi động lại
//         notification-service giữa chừng (TC-025, NFR-003, EC-007). Cần NOTIFICATION_RESTART=<lệnh khởi động lại>.
// Tuỳ chọn: TRIAL=yes chạy số nhỏ để thử script (không phải bằng chứng); NOTIFY_LIMIT_MS chỉ cho phép siết
// ngưỡng 2000 ms; SCAN_VALUES=<file> ghi lại vé, token, từ khoá đã dùng để scan-logs.cjs tìm trong log.
// Script tạo tài khoản, 100.000 hồ sơ giả và một client đăng nhập bằng mật khẩu:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   NOTIFICATION_DB_CONTAINER=<container postgres của notification-service> node infra/load-social.cjs <lệnh>
const { execFileSync, spawn } = require('node:child_process')
const { appendFileSync } = require('node:fs')
const { loadavg } = require('node:os')
const { monitorEventLoopDelay } = require('node:perf_hooks')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, NOTIFICATION_DB_CONTAINER, LOADTEST_DISPOSABLE } = process.env
const { NOTIFICATION_RESTART, SCAN_VALUES } = process.env
const MODE = process.argv[2]
const TRIAL = process.env.TRIAL === 'yes'
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !NOTIFICATION_DB_CONTAINER || !['api', 'burst', 'latency', 'full'].includes(MODE) || (MODE === 'full' && !NOTIFICATION_RESTART)) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, NOTIFICATION_DB_CONTAINER và chọn lệnh: api, burst, latency, full (full cần thêm NOTIFICATION_RESTART).')
  process.exit(2)
}
const KC = 'http://localhost:8180'
const API = 'http://localhost:8080'
const USERS = MODE === 'full' ? (TRIAL ? 40 : 1000) : TRIAL && MODE === 'latency' ? 20 : 500
const NOTIFY_LIMIT_MS = Math.min(Number(process.env.NOTIFY_LIMIT_MS ?? 2000), 2000)
const REVOKE_LIMIT_MS = 5000
const RECONNECT_LIMIT_MS = 60_000
// Trễ vòng lặp của chính máy đo: quá mức này thì số đo không đáng tin.
const LOOP_LIMIT_MS = 50
const note = (kind, value) => SCAN_VALUES && appendFileSync(SCAN_VALUES, `${kind}\t${value}\n`, { mode: 0o600 })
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
    status = r.status
    data = await r.json().catch(() => undefined)
  } catch { /* status 0: mất kết nối hoặc quá 15 giây */ }
  return { ms: performance.now() - start, status, data }
}

async function prepare() {
  const [ui] = await kc('GET', '/clients?clientId=voyager-ui')
  await kc('POST', '/clients', { clientId: 'loadtest', publicClient: true, directAccessGrantsEnabled: true, standardFlowEnabled: false, protocolMappers: (ui.protocolMappers ?? []).map(({ id, ...m }) => m) })
  await kc('PUT', '', { accessTokenLifespan: 3600, ssoSessionIdleTimeout: 7200 })
  await pool(USERS, 10, async (i) => {
    const email = `social${i}@example.test`
    await kc('POST', '/users', { username: email, email, firstName: 'Tai', lastName: String(i), emailVerified: true, enabled: true, credentials: [{ type: 'password', value: PASSWORD, temporary: false }] })
    const r = await tokenCall('voyager', { grant_type: 'password', client_id: 'loadtest', username: email, password: PASSWORD, scope: 'openid' })
    tokens[i] = (await r.json()).access_token
    if (!tokens[i]) throw new Error(`đăng nhập người ${i} lỗi ${r.status}`)
    note('token', tokens[i])
    const me = await call(i, 'GET', '/api/users/me')
    ids[i] = me.data.userId
    versions[i] = me.data.version
  })
  sql(`insert into users (user_id, email, display_name, language, currency)
       select gen_random_uuid(), 'gia' || n || '@example.test', (array['Nguyễn','Trần','Lê','Phạm','Hoàng','Đỗ','Vũ','Bùi'])[1 + floor(random() * 8)]
         || ' ' || (array['Văn','Thị','Minh','Ngọc','Đức'])[1 + floor(random() * 5)]
         || ' ' || (array['An','Bình','Chi','Dũng','Hà','Lan','Tâm'])[1 + floor(random() * 7)]
         || case when n % 1000 = 0 then ' Xuyến' else '' end, 'vi', 'VND' from generate_series(1, 100000) n;
       insert into usernames (username_key, user_id, display)
       select 'gia_' || row_number() over (), user_id, 'gia_' || row_number() over () from users where email like 'gia%';
       analyze;`)
  // Mỗi người có sẵn 200 thông báo của 200 người khác nhau, 20 cái chưa đọc.
  const people = ids.map((id) => `'${id}'::uuid`).join(',')
  sql(`with p as (select a, row_number() over () - 1 as i from unnest(array[${people}]) a),
         made as (insert into notifications (recipient_id, kind, source_key, created_at, read_at)
           select p.a, 'FRIEND_ACCEPTED', 'tai:' || n || ':' || p.i, now() - make_interval(mins => 200 - n), case when n <= 180 then now() end
           from generate_series(1, 200) n, p returning id, source_key)
       insert into notification_actors select made.id, p.a, now() from made
         join p on p.i = (split_part(source_key, ':', 3)::int + split_part(source_key, ':', 2)::int) % ${USERS};
       analyze;`, NOTIFICATION_DB_CONTAINER, 'voyager_notification')
  console.log(`chuẩn bị: ${USERS} người đăng nhập, ${sql('select count(*) from users')} hồ sơ`)
}

// Mỗi thao tác trả [tên, method, path, body, các mã coi là đúng].
const WORDS = ['nguyen', 'an', 'tran van', 'bình', 'le', 'xuyen', 'do', 'chi', 'hoàng ngọc', '@gia_1', '@gia_99999', 'khong co ai', 'minh', 'bui thi']
const renamed = new Set()
// Thông báo mỗi người vừa thấy trong chuông, để đọc từng cái như khi bấm vào.
const bells = []
const versions = []
const ids = []
// Phần nhỏ lấy đều ra từ hỗn hợp chính, nên tỷ lệ giữa các API cũ giữ nguyên.
const EXTRA_SHARE = 0.08
function nextAction(i) {
  return Math.random() < EXTRA_SHARE ? extraAction(i) : mainAction(i)
}
function extraAction(i) {
  const pick = Math.random()
  if (pick < 0.2) return ['GET online', 'GET', '/api/presence/me', undefined, [200]]
  if (pick < 0.3) return ['PUT online', 'PUT', '/api/presence/me', { visible: Math.random() < 0.8 }, [200]]
  if (pick < 0.55) {
    const ids = bells[i]
    // Chưa mở chuông lần nào thì mở trước, như người dùng thật.
    if (!ids?.length) return ['GET chuông', 'GET', '/api/notifications', undefined, [200]]
    return ['PUT đọc một thông báo', 'PUT', `/api/notifications/${ids[Math.floor(Math.random() * ids.length)]}/read`, undefined, [204, 404]]
  }
  if (pick < 0.7) return ['GET người theo dõi', 'GET', `/api/users/${ids[i]}/followers`, undefined, [200]]
  if (pick < 0.85) return ['GET đang theo dõi', 'GET', `/api/users/${ids[i]}/following`, undefined, [200]]
  return ['POST xin vé', 'POST', '/api/notifications/ws-tickets', undefined, [201]]
}
function mainAction(i) {
  const dice = Math.random()
  if (dice < 0.35) return ['GET me', 'GET', '/api/users/me', undefined, [200]]
  if (dice < 0.43) return ['GET chuông', 'GET', '/api/notifications', undefined, [200]]
  if (dice < 0.49) return ['GET số chưa đọc', 'GET', '/api/notifications/unread-count', undefined, [200]]
  if (dice < 0.6) return ['GET hồ sơ theo id', 'GET', `/api/users/${ids[Math.floor(Math.random() * USERS)]}`, undefined, [200]]
  if (dice < 0.65) return ['GET hồ sơ theo tên', 'GET', `/api/users/by-username/gia_${1 + Math.floor(Math.random() * 100000)}`, undefined, [200]]
  if (dice < 0.78) return ['GET tìm người', 'GET', `/api/users?q=${encodeURIComponent(WORDS[Math.floor(Math.random() * WORDS.length)])}`, undefined, [200]]
  if (dice < 0.86) {
    // Mỗi người chỉ mời vài người kề bên, nên có cả mời mới, mời chéo và gửi lặp.
    const other = ids[(i + 1 + Math.floor(Math.random() * 5)) % USERS]
    const back = ids[(i + USERS - 1 - Math.floor(Math.random() * 5)) % USERS]
    // Chặn người ngoài nhóm được mời và theo dõi ở trên, để 404 ở các thao tác đó luôn là lỗi thật.
    const apart = ids[(i + 10) % USERS]
    const pick = Math.random()
    if (pick < 0.4) return ['POST mời kết bạn', 'POST', '/api/users/me/friend-requests', { userId: other }, [200, 429]]
    if (pick < 0.6) return ['POST chấp nhận', 'POST', `/api/users/me/friend-requests/${back}/accept`, undefined, [200, 404]]
    if (pick < 0.7) return ['PUT theo dõi', 'PUT', `/api/users/me/following/${other}`, undefined, [200, 403]]
    if (pick < 0.76) return ['DELETE theo dõi', 'DELETE', `/api/users/me/following/${other}`, undefined, [204]]
    if (pick < 0.88) return ['GET bạn bè', 'GET', `/api/users/${ids[i]}/friends`, undefined, [200]]
    if (pick < 0.9) return ['PUT chặn', 'PUT', `/api/users/me/blocks/${apart}`, undefined, [204]]
    if (pick < 0.93) return ['DELETE chặn', 'DELETE', `/api/users/me/blocks/${apart}`, undefined, [204]]
    if (pick < 0.94) return ['GET đã chặn', 'GET', '/api/users/me/blocks', undefined, [200]]
    if (pick < 0.97) return ['DELETE bạn', 'DELETE', `/api/users/me/friends/${other}`, undefined, [204]]
    return ['GET lời mời', 'GET', '/api/users/me/friend-requests?direction=INCOMING', undefined, [200]]
  }
  if (dice < 0.87) return ['PUT đọc tất cả', 'PUT', '/api/notifications/read-all', { upTo: 50000 + Math.floor(Math.random() * 50000) }, [204]]
  if (dice < 0.89) return ['PUT visibility', 'PUT', '/api/users/me/visibility', { visibility: ['MEMBERS', 'FRIENDS', 'ONLY_ME'][Math.floor(Math.random() * 3)] }, [200]]
  if (!renamed.has(i)) {
    renamed.add(i)
    return ['PUT username', 'PUT', '/api/users/me/username', { username: `tai.${i}.${Date.now() % 1e6}` }, [200]]
  }
  if (Math.random() < 0.5) {
    return ['PUT username (chưa đủ ngày)', 'PUT', '/api/users/me/username', { username: `lai.${i}` }, [409]]
  }
  return ['PUT me', 'PUT', '/api/users/me', { displayName: `Tai ${i}`, bio: 'do tai', language: 'vi', currency: 'VND', version: versions[i] }, [200]]
}

// apart: tên API thuộc service đang bị khởi động lại; báo riêng, không tính đạt hay không đạt.
async function measure(label, seconds, { active = USERS, apart, stats } = {}) {
  const seen = {}
  const end = Date.now() + seconds * 1000
  await Promise.all(Array.from({ length: active }, async (_, i) => {
    await sleep(Math.random() * 5000)
    while (Date.now() < end) {
      const [name, method, path, body, expected] = nextAction(i)
      const { ms, status, data } = await call(i, method, path, body)
      // Như giao diện: lần lưu sau dùng phiên bản vừa nhận.
      if (status === 200 && method === 'PUT' && data?.version !== undefined) versions[i] = data.version
      if (name === 'GET chuông' && status === 200) bells[i] = data.items.map((it) => it.id)
      if (name === 'POST xin vé' && status === 201) note('ticket', data.ticket)
      const row = (seen[name] ??= { times: [], bad: {} })
      row.times.push(ms)
      if (!expected.includes(status)) row.bad[status] = (row.bad[status] ?? 0) + 1
      if (stats) stats.other5xx += status >= 500 && !/^\/api\/(notifications|presence)/.test(path) ? 1 : 0
      await sleep(3000 + Math.random() * 4000)
    }
  }))
  console.log(label)
  let passed = true
  for (const [name, { times, bad }] of Object.entries(seen)) {
    times.sort((a, b) => a - b)
    const at = (p) => times[Math.min(times.length - 1, Math.floor(times.length * p))].toFixed(0)
    const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
    const ok = times[Math.floor(times.length * 0.95)] <= LIMIT_MS && errors < LIMIT_ERRORS
    const separate = apart?.(name)
    passed &&= separate || ok
    console.log(`  ${separate ? 'GIÁN ĐOẠN (không tính đạt)' : ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${name}: n=${times.length} p50=${at(0.5)}ms p95=${at(0.95)}ms p99=${at(0.99)}ms max=${times.at(-1).toFixed(0)}ms lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)}`)
  }
  return passed
}


// 100 người gửi, mỗi người 10 lời mời, mỗi lượt tới những người nhận khác nhau.
async function burst(round) {
  const N = 1000
  const answered = new Map()
  let refused = 0
  await Promise.all(Array.from({ length: N }, async (_, n) => {
    await sleep(n * 10)
    const from = n % 100
    const to = 100 + ((from * 10 + Math.floor(n / 100) + round * 200) % 400)
    const { status } = await call(from, 'POST', '/api/users/me/friend-requests', { userId: ids[to] })
    if (status === 200) answered.set(`${ids[to]}|${ids[from]}`, Date.now())
    else refused++
  }))
  const arrived = new Map()
  for (let wait = 0; wait < 60 && arrived.size < answered.size; wait++) {
    await sleep(500)
    for (const line of sql("select recipient_id || '|' || actor_id || '|' || extract(epoch from at) * 1000 from arrivals", NOTIFICATION_DB_CONTAINER, 'voyager_notification').split('\n').filter(Boolean)) {
      const [to, from, at] = line.split('|')
      if (answered.has(`${to}|${from}`)) arrived.set(`${to}|${from}`, Number(at))
    }
  }
  const times = [...arrived].map(([key, at]) => at - answered.get(key)).sort((a, b) => a - b)
  const at = (p) => times[Math.min(times.length - 1, Math.floor(times.length * p))]?.toFixed(0)
  const ok = times.length === N && Number(at(0.95)) <= 2000
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} lượt ${round + 1}: đủ ${times.length}/${N}, bị từ chối ${refused}, từ lúc API trả lời tới lúc lưu p50=${at(0.5)}ms p95=${at(0.95)}ms max=${at(1)}ms`)
  return ok
}

// ---- Kết nối WebSocket ----

function quantiles(times) {
  if (!times.length) return 'không có số đo'
  const sorted = [...times].sort((a, b) => a - b)
  const at = (p) => sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))].toFixed(0)
  return `p50=${at(0.5)}ms p95=${at(0.95)}ms p99=${at(0.99)}ms max=${at(1)}ms min=${sorted[0].toFixed(0)}ms`
}
const p95 = (times) => [...times].sort((a, b) => a - b)[Math.min(times.length - 1, Math.floor(times.length * 0.95))]
const verdict = (ok) => (ok ? 'ĐẠT ' : 'KHÔNG ĐẠT')

// Đo trễ vòng lặp của máy đo trong đúng khoảng chạy work.
async function watched(work) {
  const loop = monitorEventLoopDelay({ resolution: 10 })
  loop.enable()
  const result = await work()
  loop.disable()
  const late = loop.percentile(99) / 1e6
  console.log(`  máy đo: trễ vòng lặp p99=${late.toFixed(1)}ms max=${(loop.max / 1e6).toFixed(1)}ms, load máy 1 phút=${loadavg()[0].toFixed(1)}${late > LOOP_LIMIT_MS ? ' — SỐ ĐO KHÔNG ĐÁNG TIN' : ''}`)
  return { ...result, reliable: late <= LOOP_LIMIT_MS }
}

const connections = []
let stopping = false

// Một tab: giữ một kết nối; reconnect thì chờ như realtimeService.ts (lần đầu ngẫu nhiên 0-10 giây,
// các lần sau 10 giây; bị 4429 chờ 30 giây).
function tab(user, reconnect) {
  const it = { user, open: false, socket: undefined, created: new Map(), ids: new Set(), repeated: 0, losses: [], retried: false, failed: {} }
  const retry = (delay) => {
    if (stopping || !reconnect) return
    const wait = delay ?? (it.retried ? 10_000 : Math.random() * 10_000)
    it.retried = true
    setTimeout(() => void it.connect().catch(() => {}), wait)
  }
  it.connect = async () => {
    const { status, data } = await call(user, 'POST', '/api/notifications/ws-tickets')
    if (status !== 201) {
      it.failed[`vé ${status}`] = (it.failed[`vé ${status}`] ?? 0) + 1
      retry()
      throw new Error(`xin vé ${status}`)
    }
    note('ticket', data.ticket)
    await new Promise((done, fail) => {
      const socket = new WebSocket(`ws://localhost:8080/ws?ticket=${encodeURIComponent(data.ticket)}`, { headers: { Origin: 'http://localhost:5173' } })
      it.socket = socket
      const slow = setTimeout(() => socket.close(), 15_000)
      socket.onopen = () => {
        clearTimeout(slow)
        it.open = true
        it.retried = false
        const lost = it.losses.at(-1)
        if (lost && lost.back === undefined) lost.back = performance.now()
        done()
      }
      socket.onmessage = ({ data }) => {
        const at = performance.now()
        const message = JSON.parse(data)
        if (it.ids.has(message.id)) it.repeated++
        it.ids.add(message.id)
        if (message.type !== 'notification.created') return
        const actor = message.data.people[0].userId
        const times = it.created.get(actor) ?? []
        times.push(at)
        it.created.set(actor, times)
      }
      socket.onclose = ({ code }) => {
        clearTimeout(slow)
        if (it.open) {
          it.open = false
          it.losses.push({ at: performance.now(), code })
        } else {
          it.failed[`bắt tay ${code}`] = (it.failed[`bắt tay ${code}`] ?? 0) + 1
          fail(new Error(`bắt tay ${code}`))
        }
        retry(code === 4429 ? 30_000 : undefined)
      }
    })
  }
  connections.push(it)
  return it
}

async function connectAll(count, userOf, reconnect) {
  const start = performance.now()
  const tabs = Array.from({ length: count }, (_, n) => tab(userOf(n), reconnect))
  await pool(count, 50, (n) => tabs[n].connect())
  console.log(`mở ${count} kết nối trong ${((performance.now() - start) / 1000).toFixed(1)} giây`)
  return tabs
}

function disconnectAll() {
  stopping = true
  connections.forEach((it) => it.socket?.close())
}

// ---- latency (TC-019, TC-020) ----

let pair = 0
// Mỗi lời mời là một cặp mới (cả hai chiều): người gửi quay vòng, khoảng cách tăng sau mỗi vòng.
function newPair() {
  const from = pair % USERS
  const step = 1 + Math.floor(pair++ / USERS)
  if (step >= USERS / 2) throw new Error('hết cặp mới')
  return [from, (from + step) % USERS]
}

async function deliveries(label, count, oneByOne) {
  const sent = []
  const arrivedAll = ([from, to]) => tabsOf(to).every((it) => it.created.has(ids[from]))
  const send = async ([from, to]) => {
    const { status } = await call(from, 'POST', '/api/users/me/friend-requests', { userId: ids[to] })
    sent.push({ from, to, status, answered: performance.now() })
  }
  const settle = async (check, ms) => {
    for (const end = Date.now() + ms; Date.now() < end && !check(); ) await sleep(oneByOne ? 5 : 100)
  }
  if (oneByOne) {
    for (let n = 0; n < count; n++) {
      const next = newPair()
      await send(next)
      await settle(() => arrivedAll(next), 10_000)
    }
  } else {
    const start = performance.now()
    await Promise.all(Array.from({ length: count }, async (_, n) => {
      await sleep(n * (10_000 / count))
      await send(newPair())
    }))
    console.log(`  gửi và nhận trả lời ${count} lời mời trong ${((performance.now() - start) / 1000).toFixed(1)} giây`)
    await settle(() => sent.every((it) => arrivedAll([it.from, it.to])), 60_000)
  }
  // Chờ thêm để bản lặp (nếu có) kịp tới.
  await sleep(2000)
  const times = []
  let missing = 0
  let twice = 0
  const refused = {}
  for (const { from, to, status, answered } of sent) {
    if (status !== 200) {
      refused[status] = (refused[status] ?? 0) + 1
      continue
    }
    for (const it of tabsOf(to)) {
      const got = it.created.get(ids[from])
      if (!got) missing++
      else {
        times.push(got[0] - answered)
        twice += got.length - 1
      }
    }
  }
  const expected = count * 2
  const ok = times.length === expected && twice === 0 && p95(times) <= NOTIFY_LIMIT_MS
  console.log(`  ${verdict(ok)} ${label}: nhận ${times.length}/${expected} tin (2 tab), thiếu ${missing}, lặp ${twice}, lời mời bị từ chối ${JSON.stringify(refused)}; từ lúc API trả lời tới lúc client nhận ${quantiles(times)} (ngưỡng p95 ≤ ${NOTIFY_LIMIT_MS}ms); số tin tới trước câu trả lời API: ${times.filter((t) => t < 0).length}`)
  return { ok }
}

let tabs = []
const tabsOf = (user) => [tabs[user], tabs[user + USERS]]

async function revoke() {
  const out = TRIAL ? 5 : 50
  const chosen = Array.from({ length: out }, (_, n) => (n * Math.floor(USERS / out)) % USERS)
  const asked = new Map()
  const answered = new Map()
  const status = {}
  // Rải đăng xuất qua hơn hai chu kỳ tra 3 giây, để đo cả trường hợp xấu nhất.
  await Promise.all(chosen.map(async (user, n) => {
    await sleep(n * (7000 / out))
    asked.set(user, performance.now())
    const r = await call(user, 'POST', '/api/users/me/logout')
    answered.set(user, performance.now())
    status[r.status] = (status[r.status] ?? 0) + 1
  }))
  await sleep(12_000)
  const fromRequest = []
  const fromAnswer = []
  let stillOpen = 0
  let wrongCode = 0
  for (const user of chosen) {
    for (const it of tabsOf(user)) {
      const lost = it.losses[0]
      if (!lost) stillOpen++
      else if (lost.code !== 4401) wrongCode++
      else {
        fromRequest.push(lost.at - asked.get(user))
        fromAnswer.push(lost.at - answered.get(user))
      }
    }
  }
  const others = tabs.filter((it) => !chosen.includes(it.user))
  const dropped = others.filter((it) => !it.open || it.losses.length).length
  const ok = status[204] === out && stillOpen === 0 && wrongCode === 0 && dropped === 0 && Math.max(...fromRequest) <= REVOKE_LIMIT_MS
  console.log(`  ${verdict(ok)} đăng xuất ${out} người (${out * 2} kết nối), mã trả về ${JSON.stringify(status)}: đóng 4401 ${fromRequest.length}, còn mở ${stillOpen}, mã khác ${wrongCode}; từ lúc gửi yêu cầu ${quantiles(fromRequest)} (ngưỡng max ≤ ${REVOKE_LIMIT_MS}ms); từ lúc API trả lời ${quantiles(fromAnswer)}; kết nối của người khác bị đóng ${dropped}/${others.length}`)
  return { ok }
}

async function latency() {
  tabs = await connectAll(USERS * 2, (n) => n % USERS, false)
  const results = []
  const [single, burstSize] = TRIAL ? [10, 50] : [100, 1000]
  for (const round of [1, 2]) results.push(await watched(() => deliveries(`(a) lượt ${round}: ${single} lời mời lần lượt`, single, true)))
  for (const round of [1, 2]) results.push(await watched(() => deliveries(`(b) lượt ${round}: ${burstSize} lời mời trong 10 giây`, burstSize, false)))
  const lost = tabs.filter((it) => it.losses.length).length
  const repeated = tabs.reduce((sum, it) => sum + it.repeated, 0)
  console.log(`  ${verdict(!lost && !repeated)} trước khi thu hồi: kết nối bị mất ${lost}/${tabs.length}, tin trùng id ${repeated}`)
  results.push(await watched(revoke))
  disconnectAll()
  return !lost && !repeated && results.every((it) => it.ok && it.reliable)
}

// ---- full (TC-025, EC-007) ----

async function loadRound(label, active) {
  const before = tabs.reduce((sum, it) => sum + it.losses.length, 0)
  const got = () => tabs.reduce((sum, it) => sum + it.ids.size, 0)
  const messages = got()
  const result = await watched(async () => ({ ok: await measure(label, TRIAL ? 20 : 60, { active }) }))
  const lost = tabs.reduce((sum, it) => sum + it.losses.length, 0) - before
  const open = tabs.filter((it) => it.open).length
  console.log(`  ${verdict(!lost && open === tabs.length)} kết nối: đang mở ${open}/${tabs.length}, bị mất trong lượt ${lost}, tin đã nhận ${got() - messages}`)
  return result.ok && result.reliable && !lost && open === tabs.length
}

async function restartRound() {
  const stats = { other5xx: 0 }
  tabs.forEach((it) => { it.losses = []; it.failed = {} })
  let killed
  let code
  const restart = (async () => {
    await sleep(TRIAL ? 5000 : 10_000)
    killed = performance.now()
    code = await new Promise((done) => spawn('bash', ['-c', NOTIFICATION_RESTART], { stdio: 'inherit' }).on('exit', done))
  })()
  const onNotification = (name) => /chuông|chưa đọc|đọc tất cả|đọc một|online|xin vé/.test(name)
  const result = await watched(async () => ({ ok: await measure(`lượt khởi động lại notification-service, ${USERS} người thao tác`, TRIAL ? 40 : 60, { apart: onNotification, stats }) }))
  await restart
  // Chờ quá ngưỡng để biết client chậm nhất mất bao lâu.
  while (tabs.some((it) => !it.open) && performance.now() - killed < 180_000) await sleep(500)
  const lost = tabs.filter((it) => it.losses.length)
  const back = lost.filter((it) => it.losses[0].back !== undefined)
  const sinceLoss = back.map((it) => it.losses[0].back - it.losses[0].at)
  const sinceKill = back.map((it) => it.losses[0].back - killed)
  const codes = {}
  const failed = {}
  for (const it of lost) codes[it.losses[0].code] = (codes[it.losses[0].code] ?? 0) + 1
  for (const it of tabs) for (const [key, n] of Object.entries(it.failed)) failed[key] = (failed[key] ?? 0) + n
  const inTime = sinceLoss.filter((t) => t <= RECONNECT_LIMIT_MS).length
  const reconnected = code === 0 && lost.length === tabs.length && inTime === tabs.length
  console.log(`  ${verdict(reconnected)} nối lại: lệnh khởi động lại exit ${code}; mất kết nối ${lost.length}/${tabs.length} (mã ${JSON.stringify(codes)}), nối lại được ${back.length}, trong ${RECONNECT_LIMIT_MS / 1000} giây ${inTime}; tính từ lúc mất ${quantiles(sinceLoss)}; tính từ lúc kill ${quantiles(sinceKill)}; lần thử hỏng ${JSON.stringify(failed)}`)
  console.log(`  ${verdict(stats.other5xx === 0)} user-service: số câu trả lời 5xx = ${stats.other5xx}`)
  return result.ok && result.reliable && reconnected && stats.other5xx === 0
}

async function full() {
  tabs = await connectAll(USERS, (n) => n, true)
  let passed = true
  for (const active of [USERS / 2, USERS]) {
    for (const round of [1, 2]) passed = (await loadRound(`${active} người thao tác, ${USERS} kết nối, nghỉ 3-7 giây, lượt ${round}`, active)) && passed
  }
  passed = (await restartRound()) && passed
  disconnectAll()
  return passed
}

async function burstTwice() {
  // Ghi giờ ngay trước khi commit; cùng máy nên cùng đồng hồ với script.
  sql(`create table arrivals (recipient_id uuid, actor_id uuid, at timestamptz);
       create function arrived() returns trigger language plpgsql as $$ begin
         insert into arrivals select recipient_id, new.actor_id, clock_timestamp() from notifications where id = new.notification_id;
         return null; end $$;
       create constraint trigger arrived after insert on notification_actors deferrable initially deferred
         for each row execute function arrived();`, NOTIFICATION_DB_CONTAINER, 'voyager_notification')
  console.log('1000 lời mời trong 10 giây')
  const first = await burst(0)
  return (await burst(1)) && first
}

;(async () => {
  if (TRIAL) console.log('CHẠY THỬ với số nhỏ: không phải bằng chứng')
  const started = performance.now()
  await prepare()
  console.log(`chuẩn bị mất ${((performance.now() - started) / 1000).toFixed(0)} giây`)
  // Một lần tìm với từ khoá không trùng gì, để quét log có chuỗi chắc chắn chỉ đến từ tìm kiếm.
  const canary = `canhtim${Date.now()}`
  note('từ khoá', canary)
  await call(0, 'GET', `/api/users?q=${canary}`)
  const modes = { burst: burstTwice, latency, full, api: () => measure(`${USERS} người, nghỉ 3-7 giây, 60 giây`, 60) }
  const passed = await modes[MODE]()
  console.log(`KẾT QUẢ ${MODE}: ${passed ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  if (!passed) process.exitCode = 1
})().catch((e) => { console.error(`FAIL ${e.message}`); process.exitCode = 1; disconnectAll() })
