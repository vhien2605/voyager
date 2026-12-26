// Dừng từng thành phần, giết giữa chừng (TC-021: NFR-002, NFR-006). Node 22, không cần cài thêm gói nào. --help để xem cách chạy.
const HELP = `Chạy trên stack dùng xong bỏ (script tắt, giết service và xoá chỉ mục posts):
  LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<admin Keycloak> COMMUNITY_DB_CONTAINER=<postgres community> \\
  ES_URL=<Elasticsearch của stack> <các biến dưới> node infra/outage-feed.cjs
  DOWN_<TÊN>, UP_<TÊN>     lệnh bash tắt, bật; TÊN: RABBITMQ, RECOMMEND_SERVICE, ELASTICSEARCH, COMMUNITY_SERVICE,
                           USER_SERVICE, REDIS. Lệnh UP trả về ngay cũng được, script chờ tối đa 2 phút.
  COMMUNITY_SERVICE_PID, RECOMMEND_SERVICE_PID    pid, hoặc file chứa pid, để giết bằng SIGKILL (chỉ tiến trình java)
  API_URL, KC_URL          địa chỉ gateway, Keycloak (mặc định localhost:8080, :8180)
  SCAN_VALUES              ghi chữ bài, hashtag, từ khoá đánh dấu cho scan-logs.cjs
  TRIAL=yes                chờ ngắn để thử script (không phải bằng chứng); với TRIAL_KC_URL, TRIAL_API_URL: máy chủ giả
Đạt khi mỗi lúc ngừng trả đúng như bảng tình huống hỏng của thiết kế, 60 giây sau khi chạy lại không bài nào còn chờ, không bài
nào hiện mà tìm không ra, chỉ mục khớp database trong 15 phút, không lời gọi nào trả 500. Mã thoát: 0 đạt, 1 không đạt, 2 gọi sai.`
if (process.argv.includes('--help')) {
  console.log(HELP)
  process.exit(0)
}
const env = process.env
const COMPONENTS = ['RABBITMQ', 'RECOMMEND_SERVICE', 'ELASTICSEARCH', 'COMMUNITY_SERVICE', 'USER_SERVICE', 'REDIS']
const missing = ['ADMIN_PASSWORD', 'COMMUNITY_DB_CONTAINER', 'ES_URL', 'COMMUNITY_SERVICE_PID', 'RECOMMEND_SERVICE_PID',
  ...COMPONENTS.flatMap((name) => [`DOWN_${name}`, `UP_${name}`])].filter((name) => !env[name])
if (env.LOADTEST_DISPOSABLE !== 'yes' || missing.length) {
  console.error(`Đặt LOADTEST_DISPOSABLE=yes; còn thiếu: ${missing.join(', ') || 'không'}. Xem --help.`)
  process.exit(2)
}

const { spawn } = require('node:child_process')
const { randomUUID } = require('node:crypto')
const { appendFileSync, readFileSync } = require('node:fs')
const lib = require('./load-lib.cjs')
const { sleep, sql, call, accounts, pool } = lib

const TRIAL = env.TRIAL === 'yes'
const PEOPLE = 20
const SETTLE_MS = 60_000
// Hạn của một lượt đăng là 20 giây, vòng quét 2 giây một lần.
const CANCEL_MS = 30_000
const INDEX_MS = 900_000
const pause = (ms) => sleep(TRIAL ? 100 : ms)
const STAMP = Date.now()
const MARK = { post: `bimatbai${STAMP}`, tag: `danhdau${STAMP}` }
const note = (kind, value) => env.SCAN_VALUES && appendFileSync(env.SCAN_VALUES, `${kind}\t${value}\n`, { mode: 0o600 })

let ok = true
const check = (good, text) => {
  ok &&= good
  console.log(`  ${good ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${text}`)
}
const run = (command) => new Promise((done, fail) => spawn('bash', ['-c', command], { stdio: 'inherit' })
  .on('exit', (code) => (code === 0 ? done() : fail(new Error(`lệnh thoát ${code}: ${command}`)))))
const down = (name) => run(env[`DOWN_${name}`])
const up = (name) => run(env[`UP_${name}`])
function kill(name) {
  const value = env[`${name}_PID`]
  const pid = /^\d+$/.test(value) ? value : readFileSync(value, 'utf8').trim()
  if (!TRIAL && !readFileSync(`/proc/${pid}/cmdline`, 'utf8').includes('java')) throw new Error(`${name}: pid ${pid} không phải tiến trình java`)
  if (!TRIAL) process.kill(Number(pid), 'SIGKILL')
  console.log(`  đã giết ${name} (pid ${pid})`)
}

let errors500 = 0
async function api(i, method, path, body) {
  const answer = await call(i, method, path, body)
  if (answer.status === 500) {
    errors500++
    console.log(`  500: ${method} ${path.split('?')[0]}`)
  }
  return answer
}
async function expect(text, i, method, path, body, wanted) {
  const answer = await api(i, method, path, body)
  check(wanted.includes(answer.status), `${text}: ${answer.status} ${answer.data?.code ?? ''}, cần ${wanted.join(' hoặc ')}`)
  return answer.data
}
// Đổi người hỏi mỗi lần để không chạm giới hạn 60 lượt tìm một phút.
let turn = 0
const anyone = () => turn++ % PEOPLE
const searchPosts = (q) => api(anyone(), 'POST', '/api/search/posts', { q, size: 10 })

const community = (text) => sql(text, env.COMMUNITY_DB_CONTAINER, 'voyager_community')
const waiting = () => Number(community("select count(*) from post_publishings where state = 'WAITING';"))

// ---- Bài ----

let words = 0
async function post(author) {
  const word = `ngung${STAMP}x${words++}`
  const answer = await api(author, 'POST', '/api/posts', { clientPostId: randomUUID(), text: `Bài thử ${word} ${MARK.post} #${MARK.tag}`, visibility: 'PUBLIC' })
  return { author, word, id: answer.data?.id, status: answer.status, state: answer.data?.publishing?.state }
}
const read = (p, i = (p.author + 1) % PEOPLE) => api(i, 'GET', `/api/posts/${p.id}`)
const stateOf = async (p) => (await read(p, p.author)).data?.publishing?.state ?? null
// Người tìm cũng là người đọc ở read(), để quyền xem khớp nhau (tác giả thì luôn tìm thấy bài của mình).
const found = async (p) => (await api((p.author + 1) % PEOPLE, 'POST', '/api/search/posts', { q: p.word, size: 10 })).data?.items?.some((it) => it.id === p.id) === true

async function until(limitMs, good) {
  const from = performance.now()
  for (;;) {
    if (await good()) return (performance.now() - from) / 1000
    if (performance.now() - from > limitMs) return null
    await sleep(1000)
  }
}
async function live(author) {
  const p = await post(author)
  const seconds = p.status === 201 ? await until(SETTLE_MS, async () => (await read(p)).status === 200) : null
  if (seconds === null) throw new Error(`bài mẫu không hiện (${p.status})`)
  return p
}
const twenty = () => Promise.all(Array.from({ length: PEOPLE }, (_, i) => post(i)))

// Bài người khác đọc được thì phải tìm ra; bài không đọc được thì không được ra.
async function audit(posts) {
  let shown = 0, unfindable = 0, leaked = 0, other = 0
  for (const p of posts.filter((it) => it.id)) {
    const { status } = await read(p)
    if (status === 200) {
      shown++
      if (!(await found(p))) unfindable++
    } else if (status === 404) {
      if (await found(p)) leaked++
    } else other++
  }
  check(!unfindable && !leaked && !other, `${posts.length} bài: ${shown} đã hiện, hiện mà tìm không ra ${unfindable}, chưa hiện mà tìm ra ${leaked}, đọc lỗi ${other}`)
}

async function noneWaiting() {
  const seconds = await until(SETTLE_MS, async () => waiting() === 0)
  check(seconds !== null, seconds === null ? `sau 60 giây còn ${waiting()} bài chờ` : `không còn bài chờ sau ${seconds.toFixed(0)} giây`)
}

// ---- Chỉ mục ----

async function es(method, path, body) {
  const r = await fetch(`${env.ES_URL}${path}`, { method, headers: { 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  return r.ok ? r.json() : null
}
async function indexedIds() {
  const ids = new Set()
  let page = await es('POST', '/posts/_search?scroll=1m', { size: 5000, stored_fields: [], sort: ['_doc'] })
  while (page?.hits?.hits.length) {
    page.hits.hits.forEach((hit) => ids.add(hit._id))
    page = await es('POST', '/_search/scroll', { scroll: '1m', scroll_id: page._scroll_id })
  }
  return page ? ids : null
}
// Mỗi bài trong database có đúng một bản sao, bài đã xoá không còn.
async function same(what) {
  let missingCopies = 0, extra = 0
  const seconds = await until(INDEX_MS, async () => {
    const want = new Set(community('select id from posts;').split('\n').filter(Boolean))
    const have = (await indexedIds().catch(() => null)) ?? new Set()
    missingCopies = [...want].filter((id) => !have.has(id)).length
    extra = [...have].filter((id) => !want.has(id)).length
    return !missingCopies && !extra
  })
  check(seconds !== null, seconds === null ? `${what}: sau 15 phút chỉ mục thiếu ${missingCopies}, thừa ${extra}` : `${what}: chỉ mục khớp database sau ${seconds.toFixed(0)} giây`)
}

async function back() {
  const seconds = await until(120_000, async () => (await searchPosts('thử')).status === 200
    && (await api(anyone(), 'GET', '/api/feed')).status === 200
    && (await api(anyone(), 'POST', '/api/users/search', { q: 'Tai', page: 0, size: 5 })).status === 200)
  if (seconds === null) throw new Error('chưa chạy lại sau 2 phút')
  console.log(`  chạy lại sau ${seconds.toFixed(0)} giây`)
}

// ---- Tình huống ----

// RabbitMQ, recommend-service, Elasticsearch ngừng: đăng và sửa bị huỷ sau 20 giây, giữ nội dung.
async function publishingStops(name) {
  const edited = await live(0), removed = await live(1), narrowed = await live(2)
  const searchStops = name !== 'RABBITMQ'
  const posts = []
  const old = (await read(edited)).data
  await down(name)
  try {
    await pause(5000)
    posts.push(...(await twenty()))
    check(posts.every((p) => p.status === 201 && p.state === 'PUBLISHING'), `đăng 20 bài: ${posts.filter((p) => p.state === 'PUBLISHING').length} bài Đang đăng`)
    const word = `sua${STAMP}${name.replaceAll('_', '')}`
    const saved = await expect('sửa bài', edited.author, 'PUT', `/api/posts/${edited.id}`,
      { version: old?.version, text: `Bản sửa ${word} ${MARK.post}`, visibility: 'PUBLIC', attachmentIds: [], mentions: [] }, [200])
    check(saved?.publishing?.state === 'SAVING', `bản sửa đang chờ: ${saved?.publishing?.state}`)
    check((await read(edited)).data?.text === old?.text, 'người khác vẫn thấy bản cũ')
    const search = searchStops ? [503] : [200]
    await expect('tìm bài', anyone(), 'POST', '/api/search/posts', { q: 'thử', size: 10 }, search)
    await expect('tìm hashtag', anyone(), 'POST', '/api/search/hashtags', { q: 'dan', limit: 3 }, search)
    await expect('bảng tin', anyone(), 'GET', '/api/feed', undefined, [200])
    await expect('hộp thịnh hành', anyone(), 'GET', '/api/hashtags/trending', undefined, searchStops ? [200, 503] : [200])
    await expect('tìm người', anyone(), 'POST', '/api/users/search', { q: 'Tai', page: 0, size: 5 }, [200])
    await expect('cảm xúc', 3, 'PUT', `/api/posts/${edited.id}/reaction`, { kind: 'LIKE' }, [200])
    await expect('xoá bài', removed.author, 'DELETE', `/api/posts/${removed.id}`, undefined, [204])
    check((await read(removed)).status === 404, 'bài vừa xoá không còn đọc được')
    await expect('thu hẹp mức xem', narrowed.author, 'PUT', `/api/posts/${narrowed.id}/visibility`, { visibility: 'ONLY_ME' }, [200])
    check((await read(narrowed)).status === 404, 'bài vừa thu hẹp có hiệu lực ngay')

    const seconds = await until(CANCEL_MS, async () => (await Promise.all(posts.map(stateOf))).every((s) => s === 'CANCELLED') && (await stateOf(edited)) === 'SAVE_FAILED')
    check(seconds !== null, seconds === null ? 'sau 30 giây chưa huỷ hết' : `20 bài Chưa đăng được, bản sửa Chưa lưu được sau ${seconds.toFixed(0)} giây`)
    check((await read(edited)).data?.text === old?.text, 'bài sửa hỏng giữ nguyên bản cũ')
    check((await read(posts[0])).status === 404, 'người khác không thấy bài bị huỷ')
  } finally {
    await up(name)
  }
  await back()
  await noneWaiting()
  await expect('đăng lại', posts[0].author, 'POST', `/api/posts/${posts[0].id}/publishing`, undefined, [200])
  await expect('thử lại bản sửa', edited.author, 'POST', `/api/posts/${edited.id}/publishing`, undefined, [200])
  await noneWaiting()
  check((await read(posts[0])).status === 200, 'bài đăng lại đã hiện')
  edited.word = `sua${STAMP}${name.replaceAll('_', '')}`
  await audit([...posts, edited, removed, narrowed])
  await same(`sau khi ${name} chạy lại`)
}

const SCENARIOS = {
  RABBITMQ: () => publishingStops('RABBITMQ'),
  RECOMMEND_SERVICE: () => publishingStops('RECOMMEND_SERVICE'),
  ELASTICSEARCH: () => publishingStops('ELASTICSEARCH'),
  async COMMUNITY_SERVICE() {
    await down('COMMUNITY_SERVICE')
    try {
      await pause(8000)
      check((await post(0)).status === 503, 'đăng bài trả 503')
      await expect('bảng tin', 1, 'GET', '/api/feed', undefined, [503])
      await expect('tìm người', 2, 'POST', '/api/users/search', { q: 'Tai', page: 0, size: 5 }, [200])
    } finally {
      await up('COMMUNITY_SERVICE')
    }
    await back()
  },
  async USER_SERVICE() {
    await down('USER_SERVICE')
    try {
      await pause(8000)
      await expect('bảng tin', 1, 'GET', '/api/feed', undefined, [200, 503])
      await expect('tìm bài', 2, 'POST', '/api/search/posts', { q: 'thử', size: 10 }, [200, 503])
      await expect('tìm người', 3, 'POST', '/api/users/search', { q: 'Tai', page: 0, size: 5 }, [503])
    } finally {
      await up('USER_SERVICE')
    }
    await back()
    await noneWaiting()
  },
  async REDIS() {
    await down('REDIS')
    try {
      await pause(3000)
      const p = await live(0)
      await expect('bảng tin', 1, 'GET', '/api/feed', undefined, [200])
      check(await found(p), 'đăng và tìm vẫn chạy')
    } finally {
      await up('REDIS')
    }
    await back()
  },
  async 'giết community-service khi bài đang chờ'() {
    let posts
    // recommend-service tắt để bài còn đang chờ lúc community-service chết.
    await down('RECOMMEND_SERVICE')
    try {
      await pause(3000)
      posts = await twenty()
      check(waiting() >= PEOPLE || TRIAL, `đang chờ ${waiting()} bài`)
      kill('COMMUNITY_SERVICE')
    } finally {
      await up('RECOMMEND_SERVICE')
    }
    await up('COMMUNITY_SERVICE')
    await back()
    await noneWaiting()
    await audit(posts)
    await same('sau khi giết community-service')
  },
  async 'giết recommend-service giữa lúc lập chỉ mục'() {
    const sending = twenty()
    await sleep(200)
    kill('RECOMMEND_SERVICE')
    const posts = await sending
    await up('RECOMMEND_SERVICE')
    await back()
    await noneWaiting()
    await audit(posts)
    await same('sau khi giết recommend-service')
  },
  async 'mất cả chỉ mục'() {
    const before = await live(0)
    for (const index of Object.keys((await es('GET', '/_alias/posts')) ?? {})) await es('DELETE', `/${index}`)
    const during = await live(1)
    check(true, 'đăng bài vẫn được khi mất chỉ mục')
    await same('dựng lại')
    await back()
    await audit([before, during])
  },
}

;(async () => {
  note('chữ của bài', MARK.post)
  note('hashtag', MARK.tag)
  await accounts(PEOPLE, 'feed-ngung-', async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
  })
  await pool(PEOPLE, 10, (i) => call(i, 'GET', '/api/feed'))
  for (const [name, scenario] of Object.entries(SCENARIOS)) {
    console.log(`---- ${name}`)
    await scenario()
  }
  check(!errors500, `lời gọi trả 500: ${errors500}`)
  if (TRIAL) console.log('TRIAL: chờ ngắn, không phải bằng chứng')
  console.log(ok ? 'ĐẠT' : 'KHÔNG ĐẠT')
  process.exit(ok ? 0 : 1)
})().catch((e) => {
  console.error('hỏng giữa chừng:', e.stack)
  process.exit(1)
})
