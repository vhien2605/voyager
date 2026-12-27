#!/usr/bin/env node
/**
 * Dựng toàn bộ stack development cho e2e: hạ tầng Docker (infra/compose.yaml) và các service
 * Spring trong SERVICES. Vite do Playwright tự bật (playwright.config.ts).
 *
 *   node scripts/stack.mjs up            bật và chờ sẵn sàng, để chạy nền
 *   node scripts/stack.mjs down          tắt các service và dừng container (giữ dữ liệu)
 *   node scripts/stack.mjs status        xem thành phần nào đang chạy
 *   node scripts/stack.mjs e2e [args]    up → playwright test [args] → down (luôn tắt, kể cả khi test fail)
 *
 * Cấu hình đọc từ infra/.env (không commit). Mọi biến trong đó được truyền cho các service và cho
 * Playwright (ví dụ SEED_PASSWORD cho test dùng tài khoản mẫu). JAVA_HOME_25 là tuỳ chọn: thư mục
 * JDK 25; nếu bỏ trống thì dùng JAVA_HOME của máy.
 *
 * place-ingest (C-21): trước khi bật place-service, script sinh fixture OSM nhỏ của Đà Nẵng
 * (DanangMiniFixtureWriterTest) và cho place-service nạp từ file đó thay vì tải Geofabrik. Token
 * của /internal/ingest-runs được sinh ngẫu nhiên cho mỗi lần `up`, không lấy INGEST_ADMIN_TOKEN của
 * infra/.env, và được lưu ở .stack/ingest-token để `e2e` chuyển cho Playwright.
 *
 * place-service dùng database riêng `voyager_place_e2e` trong cùng container postgres-place, được
 * xoá và tạo lại mỗi lần `up`: fixture, ảnh của Commons giả và Place thử không bao giờ vào database
 * `voyager_place` dùng khi dev (place-coverage, phase Test), và mỗi lần e2e bắt đầu từ trạng thái sạch.
 *
 * place-coverage: script bật thêm Commons giả (scripts/fake-commons.mjs, cổng 18089) và trỏ
 * CommonsPhotoResolver cùng job tải ảnh của place-service về đó.
 *
 * trip-core: script bật thêm OSRM giả (scripts/fake-osrm.mjs, cổng 18090) cho trip-service.
 *
 * STACK_SKIP (biến môi trường, tuỳ chọn): tên service cách nhau bằng dấu phẩy để không bật, ví dụ
 * STACK_SKIP=media-worker khi máy chưa cài FFmpeg. Test cần service bị bỏ qua sẽ fail.
 */
import { spawn, spawnSync } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { existsSync, mkdirSync, openSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const UI_DIR = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const ROOT = resolve(UI_DIR, '..')
const INFRA = join(ROOT, 'infra')
const STATE_DIR = join(UI_DIR, '.stack')
const PIDS_FILE = join(STATE_DIR, 'pids.json')
const INGEST_TOKEN_FILE = join(STATE_DIR, 'ingest-token')
const E2E_PLACE_DB = 'voyager_place_e2e'
const E2E_TRIP_DB = 'voyager_trip_e2e'
const INGEST_FIXTURE = join(
  ROOT,
  'place-service',
  'target',
  'ingest-fixture',
  'danang-mini.osm.pbf',
)
const IS_WIN = process.platform === 'win32'
const FAKE_COMMONS_PORT = '18089'
const FAKE_COMMONS = `http://127.0.0.1:${FAKE_COMMONS_PORT}`
const FAKE_OSRM_PORT = '18090'
const FAKE_OSRM = `http://127.0.0.1:${FAKE_OSRM_PORT}`

/** Thứ tự khởi động có ý nghĩa: registry trước, rồi các service đăng ký vào nó. */
const SERVICES = [
  { name: 'eureka-server', ready: 'http://localhost:8761/eureka/apps' },
  {
    name: 'user-service',
    ready: 'http://localhost:8761/eureka/apps/USER-SERVICE',
    env: { SPRING_PROFILES_ACTIVE: 'development' }, // tài khoản mẫu, như README
  },
  // Commons giả (place-coverage): metadata, category và ảnh cho e2e, không gọi Commons thật.
  {
    name: 'fake-commons',
    ready: `${FAKE_COMMONS}/health`,
    command: [process.execPath, [join(UI_DIR, 'scripts', 'fake-commons.mjs'), FAKE_COMMONS_PORT]],
  },
  {
    name: 'place-service',
    ready: 'http://localhost:8761/eureka/apps/PLACE-SERVICE',
    // E2E không gọi Commons thật hay Google, kể cả khi infra/.env có key (ADR-005, ADR-006,
    // C-18). Resolver và job tải ảnh chỉ được gọi Commons giả; ảnh seed trỏ Commons thật nên
    // không tải được và trang của chúng vẫn dùng ảnh mặc định.
    env: {
      GOOGLE_PLACES_API_KEY: '',
      // TC-016 (place-coverage): các endpoint đã tắt cũng không trỏ dịch vụ thật.
      GOOGLE_PLACES_BASE_URL: 'http://127.0.0.1:9',
      VOYAGER_WIKIDATA_ENDPOINT: 'http://127.0.0.1:9/sparql',
      VOYAGER_PHOTOS_IMPORT_ENABLED: 'true',
      VOYAGER_PHOTOS_IMPORT_INTERVAL: '3s',
      VOYAGER_PHOTOS_IMPORT_ALLOWED_URL_PREFIXES: `${FAKE_COMMONS}/`,
      VOYAGER_COMMONS_ENABLED: 'true',
      VOYAGER_COMMONS_ENDPOINT: `${FAKE_COMMONS}/w/api.php`,
      VOYAGER_COMMONS_ALLOWED_URL_PREFIXES: `${FAKE_COMMONS}/`,
    },
    prepare: prepareIngest,
  },
  // OSRM giả (trip-core ADR-031): e2e không gọi OSRM thật.
  {
    name: 'fake-osrm',
    ready: `${FAKE_OSRM}/health`,
    command: [process.execPath, [join(UI_DIR, 'scripts', 'fake-osrm.mjs'), FAKE_OSRM_PORT]],
  },
  // trip-core (ADR-036): database e2e riêng, tạo lại mỗi lần `up`; database dev không bị đụng.
  {
    name: 'trip-service',
    ready: 'http://localhost:8761/eureka/apps/TRIP-SERVICE',
    env: { VOYAGER_ROUTING_OSRM_URL: FAKE_OSRM },
    prepare: () => {
      resetE2eDatabase('postgres-trip', E2E_TRIP_DB)
      return { TRIP_DB_URL: `jdbc:postgresql://localhost:5438/${E2E_TRIP_DB}` }
    },
  },
  { name: 'media-worker', ready: 'http://localhost:8761/eureka/apps/MEDIA-WORKER' },
  {
    name: 'notification-service',
    ready: 'http://localhost:8761/eureka/apps/NOTIFICATION-SERVICE',
  },
  // 401 nghĩa là gateway đã định tuyến tới user-service và kiểm JWT; 503 là chưa thấy service.
  { name: 'api-gateway', ready: 'http://localhost:8080/api/users/me', expect: [401] },
]
const KEYCLOAK_READY = 'http://localhost:8180/realms/voyager'
/** Biến bắt buộc trong infra/.env: thiếu thì service hoặc container không lên được. */
const REQUIRED_ENV = [
  'USER_DB_PASSWORD',
  'PLACE_DB_PASSWORD',
  'MEDIA_DB_PASSWORD',
  'NOTIFICATION_DB_PASSWORD',
  'RABBITMQ_PASSWORD',
  'STORAGE_SECRET_KEY',
  'KEYCLOAK_ADMIN_PASSWORD',
  'KEYCLOAK_ADMIN_CLIENT_SECRET',
  'KEYCLOAK_NOTIFICATION_CLIENT_SECRET',
  'TRIP_DB_PASSWORD',
  'KEYCLOAK_TRIP_CLIENT_SECRET',
]

const log = (msg) => console.log(`[stack] ${msg}`)
class StackError extends Error {}
const fail = (msg) => {
  throw new StackError(msg)
}

function readEnvFile(path) {
  if (!existsSync(path)) {
    fail(`thiếu ${path}. Chạy: cp infra/.env.example infra/.env rồi đặt mật khẩu.`)
  }
  const env = {}
  for (const line of readFileSync(path, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$/)
    if (m) env[m[1]] = m[2].replace(/^(['"])(.*)\1$/, '$2')
  }
  for (const key of REQUIRED_ENV) {
    // Biến môi trường của tiến trình cũng được (docker compose và các service đều đọc nó).
    if (!env[key] && !process.env[key]) fail(`${key} trong infra/.env đang trống.`)
  }
  return env
}

function javaHome(env) {
  const home = env.JAVA_HOME_25 || process.env.JAVA_HOME_25 || process.env.JAVA_HOME
  if (!home) fail('không tìm thấy JDK: đặt JAVA_HOME_25 trong infra/.env hoặc JAVA_HOME của máy.')
  const java = join(home, 'bin', IS_WIN ? 'java.exe' : 'java')
  const out = spawnSync(java, ['-version'], { encoding: 'utf8' })
  const major = Number((out.stderr || '').match(/version "(\d+)/)?.[1])
  if (!(major >= 25)) {
    fail(`JDK tại ${home} là bản ${major || '?'}, cần 25. Đặt JAVA_HOME_25 trong infra/.env.`)
  }
  return home
}

function run(cmd, args, opts = {}) {
  const res = spawnSync(cmd, args, { stdio: 'inherit', shell: IS_WIN, ...opts })
  if (res.status !== 0) fail(`lệnh thất bại (${res.status}): ${cmd} ${args.join(' ')}`)
}

function compose(args) {
  run('docker', [
    'compose',
    '-f',
    join(INFRA, 'compose.yaml'),
    '--env-file',
    join(INFRA, '.env'),
    ...args,
  ])
}

async function probe(url, expect) {
  try {
    const res = await fetch(url, { signal: AbortSignal.timeout(2000) })
    return expect ? expect.includes(res.status) : res.ok
  } catch {
    return false
  }
}

async function waitFor(label, url, { expect, timeoutMs = 240_000, alive } = {}) {
  const start = Date.now()
  while (Date.now() - start < timeoutMs) {
    if (await probe(url, expect)) {
      log(`${label} sẵn sàng (${Math.round((Date.now() - start) / 1000)}s)`)
      return
    }
    if (alive && !alive())
      fail(`${label} đã dừng trước khi sẵn sàng. Xem ${join(STATE_DIR, 'logs')}.`)
    await new Promise((r) => setTimeout(r, 2000))
  }
  fail(`${label} chưa sẵn sàng sau ${timeoutMs / 1000}s (${url}). Xem ${join(STATE_DIR, 'logs')}.`)
}

const readPids = () => (existsSync(PIDS_FILE) ? JSON.parse(readFileSync(PIDS_FILE, 'utf8')) : {})

function isAlive(pid) {
  try {
    process.kill(pid, 0)
    return true
  } catch {
    return false
  }
}

function killTree(pid) {
  if (!isAlive(pid)) return
  if (IS_WIN) spawnSync('taskkill', ['/PID', String(pid), '/T', '/F'], { stdio: 'ignore' })
  else {
    try {
      process.kill(-pid, 'SIGTERM') // cả process group: mvnw và JVM con
    } catch {
      /* đã dừng */
    }
  }
}

/** Bật stack; nếu hỏng giữa chừng thì tắt phần đã bật (log vẫn giữ trong .stack/logs). */
let launched = false // true khi lệnh này đã thực sự bật container hoặc service

async function up() {
  try {
    await start()
  } catch (error) {
    if (error instanceof StackError && launched) {
      console.error(`[stack] LỖI: ${error.message}`)
      error.reported = true
      log('dọn phần đã bật…')
      down()
    }
    throw error
  }
}

async function start() {
  const env = readEnvFile(join(INFRA, '.env'))
  const home = javaHome(env)
  const pids = readPids()
  if (Object.values(pids).some(isAlive)) {
    log('stack đã đang chạy (xem `status`). Dùng `down` trước nếu muốn khởi động lại.')
    return
  }

  log('bật hạ tầng Docker (infra/compose.yaml)…')
  launched = true
  compose(['up', '-d'])
  await waitFor('keycloak', KEYCLOAK_READY)

  mkdirSync(join(STATE_DIR, 'logs'), { recursive: true })
  const childEnv = {
    ...process.env,
    ...env,
    JAVA_HOME: home,
    PATH: `${join(home, 'bin')}${IS_WIN ? ';' : ':'}${process.env.PATH}`,
  }
  const started = {}
  const skip = new Set(
    (process.env.STACK_SKIP ?? '')
      .split(',')
      .map((name) => name.trim())
      .filter(Boolean),
  )
  for (const svc of SERVICES) {
    if (skip.has(svc.name)) {
      log(`bỏ qua ${svc.name} (STACK_SKIP)`)
      continue
    }
    const extraEnv = svc.prepare ? svc.prepare(childEnv) : {}
    const out = openSync(join(STATE_DIR, 'logs', `${svc.name}.log`), 'w')
    const cwd = svc.command ? UI_DIR : join(ROOT, svc.name)
    // Đường dẫn tuyệt đối: cmd có thể bị cấm tìm lệnh trong thư mục hiện tại
    // (NoDefaultCurrentDirectoryInExePath).
    const mvnw = IS_WIN ? `"${join(cwd, 'mvnw.cmd')}"` : join(cwd, 'mvnw')
    const [cmd, args] = svc.command ?? [mvnw, ['-q', '-ntp', 'spring-boot:run']]
    const child = spawn(cmd, args, {
      cwd,
      env: { ...childEnv, ...svc.env, ...extraEnv },
      stdio: ['ignore', out, out],
      detached: true,
      shell: IS_WIN && !svc.command,
      windowsHide: true,
    })
    child.unref()
    started[svc.name] = child.pid
    writeFileSync(PIDS_FILE, JSON.stringify(started, null, 2))
    log(`khởi động ${svc.name} (pid ${child.pid}, log .stack/logs/${svc.name}.log)…`)
    await waitFor(svc.name, svc.ready, { expect: svc.expect, alive: () => isAlive(child.pid) })
  }
  log('stack sẵn sàng. Chạy test: npm run e2e  ·  tắt: npm run stack:down')
}

/**
 * Sinh fixture OSM và token e2e cho place-service (TC-030). Trả về biến môi trường riêng của nó:
 * nạp từ file fixture, poll nhanh để run bắt đầu trong vài giây.
 */
function prepareIngest(childEnv) {
  log('sinh fixture OSM cho place-ingest (DanangMiniFixtureWriterTest)…')
  const cwd = join(ROOT, 'place-service')
  const mvnw = IS_WIN ? `"${join(cwd, 'mvnw.cmd')}"` : join(cwd, 'mvnw')
  const res = spawnSync(mvnw, ['-q', '-ntp', 'test', '-Dtest=DanangMiniFixtureWriterTest'], {
    cwd,
    env: childEnv,
    stdio: 'inherit',
    shell: IS_WIN,
    windowsHide: true,
  })
  if (res.status !== 0 || !existsSync(INGEST_FIXTURE))
    fail('không sinh được fixture OSM của place-ingest.')
  resetE2eDatabase('postgres-place', E2E_PLACE_DB)
  const token = randomBytes(32).toString('hex')
  writeFileSync(INGEST_TOKEN_FILE, token)
  return {
    VOYAGER_INGEST_ENABLED: 'true',
    VOYAGER_INGEST_SOURCE_FILE: INGEST_FIXTURE,
    VOYAGER_INGEST_POLL_INTERVAL: '2s',
    // Wikidata Enrichment gọi query.wikidata.org: tắt trong e2e (C-18, như job ảnh).
    VOYAGER_WIKIDATA_ENABLED: 'false',
    INGEST_ADMIN_TOKEN: token,
    PLACE_DB_URL: `jdbc:postgresql://localhost:5437/${E2E_PLACE_DB}`,
  }
}

/** Xoá và tạo lại một database e2e; database dev cùng container không bị đụng. */
function resetE2eDatabase(container, database) {
  log(`tạo lại database ${database}…`)
  const sql = `drop database if exists ${database} with (force);\ncreate database ${database};\n`
  const res = spawnSync(
    'docker',
    [
      'compose',
      '-f',
      join(INFRA, 'compose.yaml'),
      '--env-file',
      join(INFRA, '.env'),
      'exec',
      '-T',
      container,
      'psql',
      '-U',
      'voyager',
      '-d',
      'postgres',
      '-v',
      'ON_ERROR_STOP=1',
      '-q',
    ],
    { input: sql, stdio: ['pipe', 'inherit', 'inherit'], windowsHide: true },
  )
  if (res.status !== 0) fail(`không tạo lại được database ${database}.`)
}

function down() {
  const pids = readPids()
  for (const [name, pid] of Object.entries(pids).reverse()) {
    if (isAlive(pid)) log(`tắt ${name} (pid ${pid})`)
    killTree(pid)
  }
  rmSync(PIDS_FILE, { force: true })
  rmSync(INGEST_TOKEN_FILE, { force: true })
  if (existsSync(join(INFRA, '.env'))) {
    log('dừng container (dữ liệu được giữ lại)…')
    compose(['stop'])
  }
  log('đã tắt.')
}

async function status() {
  const pids = readPids()
  const rows = [
    ['keycloak', KEYCLOAK_READY, undefined, null],
    ...SERVICES.map((s) => [s.name, s.ready, s.expect, pids[s.name]]),
  ]
  for (const [name, url, expect, pid] of rows) {
    const ok = await probe(url, expect)
    log(`${ok ? 'ĐANG CHẠY' : 'không chạy'}  ${name}${pid ? ` (pid ${pid})` : ''}`)
  }
}

async function e2e(args) {
  const pre = readPids()
  const owned = !Object.values(pre).some(isAlive) // chỉ tắt những gì lệnh này tự bật
  await up()
  let res
  try {
    res = spawnSync('npx', ['playwright', 'test', ...args], {
      cwd: UI_DIR,
      env: {
        ...process.env,
        ...readEnvFile(join(INFRA, '.env')),
        // Token của lần `up` này; không có file (place-service bị bỏ qua) thì xoá token của .env.
        INGEST_ADMIN_TOKEN: existsSync(INGEST_TOKEN_FILE)
          ? readFileSync(INGEST_TOKEN_FILE, 'utf8')
          : '',
      },
      stdio: 'inherit',
      shell: IS_WIN,
    })
  } finally {
    if (owned) down()
    else log('stack có sẵn từ trước nên được giữ nguyên.')
  }
  process.exit(res.status ?? 1)
}

const [command, ...rest] = process.argv.slice(2)
const commands = { up, down, status, e2e: () => e2e(rest) }
try {
  if (!commands[command]) fail('dùng: stack.mjs up | down | status | e2e [tham số playwright]')
  await commands[command]()
} catch (error) {
  if (!(error instanceof StackError)) throw error
  if (!error.reported) console.error(`[stack] LỖI: ${error.message}`)
  process.exit(1)
}
