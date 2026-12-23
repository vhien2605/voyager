// Đo tải M16 (NFR-003, NFR-004). Node 22, không cần cài thêm gì.
//   api: 500 người gọi các API mới trong 60 giây (TC-029).
//   burst: 1000 lời mời trong 10 giây, đo tới lúc thông báo được lưu, hai lượt (TC-030).
// Script tạo tài khoản, 100.000 hồ sơ giả và một client đăng nhập bằng mật khẩu:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   NOTIFICATION_DB_CONTAINER=<container postgres của notification-service> node infra/load-social.cjs <lệnh>
const { execFileSync } = require('node:child_process')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, NOTIFICATION_DB_CONTAINER, LOADTEST_DISPOSABLE } = process.env
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !NOTIFICATION_DB_CONTAINER || !['api', 'burst'].includes(process.argv[2])) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, NOTIFICATION_DB_CONTAINER và chọn lệnh: api, burst.')
  process.exit(2)
}
const KC = 'http://localhost:8180'
const API = 'http://localhost:8080'
const USERS = 500
const PASSWORD = 'matkhau-tai-1'
const LIMIT_MS = 1000
const LIMIT_ERRORS = 0.01
const sleep = (ms) => new Promise((done) => setTimeout(done, ms))
const sql = (text, container = USER_DB_CONTAINER, db = 'voyager_user') =>
  execFileSync('docker', ['exec', '-i', container, 'psql', '-U', 'voyager', '-d', db, '-v', 'ON_ERROR_STOP=1', '-qAt'], { input: text, encoding: 'utf8' }).trim()

const tokenCall = (realm, form) =>
  fetch(`${KC}/realms/${realm}/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams(form) })
async function kc(method, path, body) {
  const login = await tokenCall('master', { grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: ADMIN_PASSWORD })
  const { access_token } = await login.json()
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
const versions = []
const ids = []
function nextAction(i) {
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

async function measure(label, seconds) {
  const seen = {}
  const end = Date.now() + seconds * 1000
  await Promise.all(Array.from({ length: USERS }, async (_, i) => {
    await sleep(Math.random() * 5000)
    while (Date.now() < end) {
      const [name, method, path, body, expected] = nextAction(i)
      const { ms, status, data } = await call(i, method, path, body)
      // Như giao diện: lần lưu sau dùng phiên bản vừa nhận.
      if (status === 200 && method === 'PUT' && data?.version !== undefined) versions[i] = data.version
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
    const ok = times[Math.floor(times.length * 0.95)] <= LIMIT_MS && errors < LIMIT_ERRORS
    passed &&= ok
    console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${name}: n=${times.length} p50=${at(0.5)}ms p95=${at(0.95)}ms p99=${at(0.99)}ms max=${times.at(-1).toFixed(0)}ms lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)}`)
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
  await prepare()
  const passed = process.argv[2] === 'burst'
    ? await burstTwice()
    : await measure(`${USERS} người, nghỉ 3-7 giây, 60 giây`, 60)
  if (!passed) process.exitCode = 1
})().catch((e) => { console.error(`FAIL ${e.message}`); process.exitCode = 1 })
