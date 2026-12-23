// Đo tải NFR-007 (TC-025). Node 22, không cần cài thêm gì.
// Script tạo 1000 tài khoản, một client cho đăng nhập bằng mật khẩu và kéo dài hạn token:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> node infra/load-test.cjs
if (process.env.LOADTEST_DISPOSABLE !== 'yes' || !process.env.ADMIN_PASSWORD) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes và ADMIN_PASSWORD; chỉ dùng trên stack bỏ đi được.')
  process.exit(2)
}
const KC = 'http://localhost:8180', API = 'http://localhost:8080'
const N = 1000, PW = 'matkhau-tai-1'
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
let admin
const tokenCall = (realm, form) => fetch(`${KC}/realms/${realm}/protocol/openid-connect/token`, { method: 'POST', body: new URLSearchParams(form) })
async function adminLogin() { admin = (await (await tokenCall('master', { grant_type: 'password', client_id: 'admin-cli', username: 'admin', password: process.env.ADMIN_PASSWORD })).json()).access_token }
const kc = async (method, path, body) => {
  await adminLogin()
  const r = await fetch(`${KC}/admin/realms/voyager${path}`, { method, headers: { Authorization: 'Bearer ' + admin, 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  if (!r.ok && r.status !== 409) throw new Error(`${method} ${path} ${r.status} ${await r.text()}`)
  return r.status === 200 ? r.json() : null
}
async function pool(n, width, fn) { let i = 0; await Promise.all(Array.from({ length: width }, async () => { while (i < n) await fn(i++) })) }
const pct = (a, p) => (a.length ? a[Math.min(a.length - 1, Math.floor((a.length * p) / 100))] : 0)
function summary(label, lat, errors, seconds) {
  lat.sort((a, b) => a - b)
  const bad = Object.values(errors).reduce((a, b) => a + b, 0)
  console.log(`${label}: requests=${lat.length + bad} rps=${((lat.length + bad) / seconds).toFixed(0)} p50=${pct(lat, 50)}ms p95=${pct(lat, 95)}ms p99=${pct(lat, 99)}ms max=${lat.at(-1) ?? 0}ms errors=${((100 * bad) / Math.max(1, lat.length + bad)).toFixed(2)}% ${JSON.stringify(errors)}`)
}
const tokens = []
const body = (i) => JSON.stringify({ displayName: 'Tai ' + i, bio: 'do tai', language: 'vi', currency: 'VND' })
const OPS = [['GET me', 'GET', '/api/users/me', 60], ['GET activities', 'GET', '/api/users/me/activities', 15], ['PUT preferences', 'PUT', '/api/users/me/preferences', 5], ['PUT me', 'PUT', '/api/users/me', 20]]
async function call(i, method, path, payload) {
  const start = Date.now()
  try {
    const r = await fetch(API + path, { method, headers: { Authorization: 'Bearer ' + tokens[i], 'Content-Type': 'application/json' }, body: payload, signal: AbortSignal.timeout(15000) })
    await r.arrayBuffer()
    return { ms: Date.now() - start, error: r.ok ? null : String(r.status) }
  } catch (e) { return { ms: Date.now() - start, error: e.name === 'TimeoutError' ? 'timeout' : (e.cause?.code ?? e.name) } }
}
function pick() { let x = Math.random() * 100; for (const o of OPS) if ((x -= o[3]) < 0) return o; return OPS[0] }
async function phase(users, thinkMin, thinkMax, seconds) {
  const lat = [], errors = {}, per = {}
  const end = Date.now() + seconds * 1000, measureFrom = Date.now() + 15000
  const vu = async (i) => {
    await sleep(Math.random() * 15000)
    while (Date.now() < end) {
      const [name, method, path] = pick()
      const payload = name === 'PUT me' ? body(i) : name === 'PUT preferences' ? '{"interests":[],"styles":[],"budgetMinor":20000000,"budgetCurrency":"VND"}' : undefined
      const r = await call(i, method, path, payload)
      if (Date.now() >= measureFrom) {
        if (r.error) errors[`${name} ${r.error}`] = (errors[`${name} ${r.error}`] ?? 0) + 1
        else { lat.push(r.ms); (per[name] ??= []).push(r.ms) }
      }
      await sleep(thinkMin + Math.random() * (thinkMax - thinkMin))
    }
  }
  await Promise.all(Array.from({ length: users }, (_, i) => vu(i)))
  summary(`${users} người, nghỉ ${thinkMin / 1000}-${thinkMax / 1000}s`, lat, errors, seconds - 15)
  for (const [k, v] of Object.entries(per)) { v.sort((a, b) => a - b); console.log(`  ${k}: n=${v.length} p95=${pct(v, 95)}ms`) }
}
;(async () => {
  await adminLogin()
  const [ui] = await kc('GET', '/clients?clientId=voyager-ui')
  await kc('POST', '/clients', { clientId: 'loadtest', publicClient: true, directAccessGrantsEnabled: true, standardFlowEnabled: false, protocolMappers: (ui.protocolMappers ?? []).map(({ id, ...m }) => m) })
  await kc('PUT', '', { accessTokenLifespan: 3600, ssoSessionIdleTimeout: 7200 })
  let t = Date.now()
  await pool(N, 10, (i) => kc('POST', '/users', { username: `load${i}@example.test`, email: `load${i}@example.test`, firstName: 'Tai', lastName: String(i), emailVerified: true, enabled: true, credentials: [{ type: 'password', value: PW, temporary: false }] }))
  console.log(`tạo ${N} tài khoản: ${((Date.now() - t) / 1000).toFixed(0)}s`)
  for (const width of [50, 200]) {
    const lat = [], errors = {}; t = Date.now()
    await pool(N, width, async (i) => {
      const s = Date.now()
      try {
        const r = await tokenCall('voyager', { grant_type: 'password', client_id: 'loadtest', username: `load${i}@example.test`, password: PW, scope: 'openid' })
        const j = await r.json()
        if (!r.ok) throw new Error(String(r.status))
        tokens[i] = j.access_token; lat.push(Date.now() - s)
      } catch (e) { errors[e.message] = (errors[e.message] ?? 0) + 1 }
    })
    summary(`đăng nhập Keycloak, ${width} cùng lúc`, lat, errors, (Date.now() - t) / 1000)
  }
  {
    const lat = [], errors = {}; t = Date.now()
    await pool(N, 100, async (i) => { const r = await call(i, 'GET', '/api/users/me'); r.error ? (errors[r.error] = (errors[r.error] ?? 0) + 1) : lat.push(r.ms) })
    summary('lần gọi đầu (tạo hồ sơ), 100 cùng lúc', lat, errors, (Date.now() - t) / 1000)
  }
  for (const users of [100, 500, 1000]) await phase(users, 3000, 7000, 90)
  await phase(1000, 500, 1500, 75)
})().catch((e) => { console.log('FAIL ' + e.message); process.exitCode = 1 })
