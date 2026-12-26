// Đo tải M18 ở mức "Nhịp thật" (TC-022: NFR-002, NFR-003). Node 22, không cần cài thêm gói nào. --help để xem cách chạy.
const HELP = `Chạy trên stack dùng xong bỏ (script tạo tài khoản, ghi thẳng database, có thể xoá chỉ mục posts):
  LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<admin Keycloak> USER_DB_CONTAINER=<postgres user> \\
  COMMUNITY_DB_CONTAINER=<postgres community> ES_URL=<Elasticsearch của stack> node infra/load-feed.cjs
Tuỳ chọn:
  API_URL, KC_URL          địa chỉ gateway, Keycloak (mặc định localhost:8080, :8180)
  REINDEX_COMMAND          chạy sau khi xoá chỉ mục thiếu dữ liệu (ví dụ khởi động lại recommend-service)
  REREAD_COMMAND           chạy đầu lúc làm nóng để recommend-service đọc lại toàn bộ và đếm thịnh hành trong lúc đo
  MEASURE_PIDS             "tên=pid hoặc file chứa pid,..." để đo RAM, CPU từng tiến trình
  MEASURE_CONTAINERS       "tên container,..." để đo RAM, CPU bằng docker stats
  SCAN_VALUES              ghi chữ bài, hashtag, từ khoá, sở thích đánh dấu cho scan-logs.cjs
  TRIAL=yes                số nhỏ để thử script (không phải bằng chứng); với TRIAL_KC_URL, TRIAL_API_URL: máy chủ giả
1.000 người lướt (một trang mỗi 10 giây, mở lại sau 5 trang), 200 người tìm mỗi 10 giây kèm 3 lượt gợi ý, 5 bài mới một giây;
200.000 bài của 10.000 người; làm nóng 15 giây rồi đo 180 giây (đủ để đề xuất phải tính lại sau 2 phút). Đạt khi từng loại p95 ≤ 1 giây và lỗi < 1%, 95% bài mới người
khác tìm được trong 2 giây, không bài nào quá 60 giây, không bài hiện mà tìm không ra, không trang nào sai quyền (kể cả bài
của tài khoản bị khoá, người đang chặn nhau) hay lặp bài, và chậm nhất 5 phút sau thì thịnh hành, số người khớp database.
Mã thoát: 0 đạt, 1 không đạt, 2 gọi sai, 3 máy đo thiếu CPU (số đo không dùng được).`
if (process.argv.includes('--help')) {
  console.log(HELP)
  process.exit(0)
}
const env = process.env
const missing = ['ADMIN_PASSWORD', 'USER_DB_CONTAINER', 'COMMUNITY_DB_CONTAINER', 'ES_URL'].filter((name) => !env[name])
if (env.LOADTEST_DISPOSABLE !== 'yes' || missing.length) {
  console.error(`Đặt LOADTEST_DISPOSABLE=yes; còn thiếu: ${missing.join(', ') || 'không'}. Xem --help.`)
  process.exit(2)
}

const { execFile, spawn } = require('node:child_process')
const { createHash, randomUUID } = require('node:crypto')
const { appendFileSync, readFileSync } = require('node:fs')
const { cpus } = require('node:os')
const lib = require('./load-lib.cjs')
const { sleep, sql, pool, call, accounts, watched, quantiles, p95 } = lib

const TRIAL = env.TRIAL === 'yes'
const N = TRIAL
  ? { authors: 200, posts: 2000, friends: 20, follows: 40, scrollers: 20, searchers: 4, newPerSecond: 1, period: 2, warmup: 3, steady: 6 }
  : { authors: 10_000, posts: 200_000, friends: 500, follows: 1000, scrollers: 1000, searchers: 200, newPerSecond: 5, period: 10, warmup: 15, steady: 180 }
const LIMIT_MS = 1000
const LIVE_MS = 2000
const STUCK_MS = 60_000
const OWN_LAG_MS = 100
const STAMP = Date.now()
const MARK = { post: `bimatbai${STAMP}`, tag: `danhdau${STAMP}`, search: `timkhongco${STAMP}`, interests: ['NIGHTLIFE', 'PHOTOGRAPHY'] }
const note = (kind, value) => env.SCAN_VALUES && appendFileSync(env.SCAN_VALUES, `${kind}\t${value}\n`, { mode: 0o600 })

const community = (text) => sql(text, env.COMMUNITY_DB_CONTAINER, 'voyager_community')
const fakeId = (name) => createHash('md5').update(name).digest('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
const AUTHORS = Array.from({ length: N.authors }, (_, n) => fakeId(`feed-m18-author-${n}`))
const uuids = (list) => `array[${list.map((id) => `'${id}'`).join(',')}]::uuid[]`
const slice = (list, from, n) => Array.from({ length: n }, (_, k) => list[(from + k) % list.length])
const fold = (text) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replaceAll('đ', 'd')
const words = (text) => new Set(fold(text).split(/[^\p{L}\p{Nd}]+/u).filter(Boolean))

async function es(method, path, body) {
  const r = await fetch(`${env.ES_URL}${path}`, { method, headers: { 'Content-Type': 'application/json' }, body: body && JSON.stringify(body) })
  if (!r.ok && r.status !== 404) throw new Error(`Elasticsearch ${method} ${path}: ${r.status}`)
  return r.status === 404 ? null : r.json()
}
const copies = async (index) => (await es('GET', `/${index}/_count`))?.count ?? 0
const searched = async (index) => (await es('GET', `/${index}/_stats/search`))?._all?.primaries?.search?.query_total ?? 0
const written = async (index) => (await es('GET', `/${index}/_stats/indexing`))?._all?.primaries?.indexing?.index_total ?? 0
const command = (text) => spawn('bash', ['-c', text], { stdio: 'inherit' })

// ---- Dữ liệu ----

const TOPICS = ['đi biển tắm nắng', 'leo núi săn mây', 'ăn phở bánh mì', 'ngồi quán cà phê', 'dạo chợ đêm', 'thăm di tích phố cổ', 'chụp ảnh sống ảo', 'mua sắm quà lưu niệm']

function seedPosts() {
  sql(`insert into users (user_id, email, display_name, language, currency)
         select id, 'tacgia-' || id || '@example.test', 'Người đăng ' || n, 'vi', 'VND' from unnest(${uuids(AUTHORS)}) with ordinality a (id, n)
         on conflict do nothing;
       insert into usernames (username_key, user_id, display)
         select 'f18_' || substr(replace(id::text, '-', ''), 1, 20), id, 'f18_' || substr(replace(id::text, '-', ''), 1, 20)
         from unnest(${uuids(AUTHORS)}) a (id) on conflict do nothing;
       analyze users; analyze usernames;`)
  const have = Number(community(`select count(*) from posts where author_id = any(${uuids(AUTHORS)});`))
  if (have >= N.posts) return console.log(`dữ liệu nền đã có: ${have} bài`)
  if (have) throw new Error(`database có ${have} bài nền, cần đúng 0 hoặc ${N.posts}: cần stack mới`)
  const started = performance.now()
  // Bài n càng lớn càng cũ, cách nhau một phút. 5% chỉ mình, khoảng 20% bạn bè, còn lại công khai; 10% có hashtag (50 thẻ);
  // một trong 5.000 bài có từ hiếm. Cảm xúc: 20.000 bài mới nhất, mỗi bài 0 đến 6 người.
  community(`begin;
    insert into posts (id, author_id, client_post_id, body, visibility, created_at)
      select gen_random_uuid(), a.ids[1 + (n * 7919::bigint) % ${N.authors}], gen_random_uuid(),
        'Chuyến đi số ' || n || ' ' || (array[${TOPICS.map((t) => `'${t}'`).join(',')}])[1 + n % ${TOPICS.length}]
          || case when n % 5000 = 7 then ' hiemco' else '' end || case when n % 10 = 1 then ' #f18tag' || (n / 10 % 50) else '' end,
        case when n % 20 = 0 then 'ONLY_ME' when n % 4 = 0 then 'FRIENDS' else 'PUBLIC' end, now() - n * interval '1 minute'
      from (select ${uuids(AUTHORS)} as ids) a, generate_series(1, ${N.posts}) n;
    insert into post_hashtags (tag, post_id, created_at) select substring(body from '#(f18tag[0-9]+)'), id, created_at from posts where body like '%#f18tag%';
    insert into reactions (target_id, user_id, post_id, kind, created_at)
      select p.id, a.ids[1 + (p.n * 31 + k) % ${N.authors}], p.id, 'LIKE', least(now(), p.created_at + k * interval '1 minute')
      from (select ${uuids(AUTHORS)} as ids) a,
        (select id, created_at, row_number() over (order by created_at desc) as n from posts where visibility = 'PUBLIC' order by created_at desc limit 20000) p,
        lateral generate_series(1, (p.n % 7)::int) k
      on conflict do nothing;
    update posts p set like_count = r.n from (select target_id, count(*) n from reactions group by 1) r where r.target_id = p.id;
    commit;
    analyze posts; analyze post_hashtags; analyze reactions;`)
  console.log(`chèn ${N.posts} bài của ${N.authors} người trong ${((performance.now() - started) / 1000).toFixed(0)} giây`)
}

// Người đăng của bài nền thứ n (cùng phép tính với câu SQL chèn bài), để khoá và chặn đúng người có bài mới nhất.
const writer = (n) => AUTHORS[(n * 7919) % N.authors]
// Người đăng 10 bài mới nhất bị khoá. Ai cũng chặn một người trong 20 người kế tiếp và bị một người trong 20 người sau đó chặn.
const LOCKED = new Set(Array.from({ length: 10 }, (_, k) => writer(1 + k)))
const blocks = (i) => [writer(11 + (i % 20)), writer(31 + (i % 20))]

function seedBarred(people) {
  const rows = people.flatMap((p) => {
    const [mine, theirs] = blocks(p.i)
    return [`('${p.id}', '${mine}', now())`, `('${theirs}', '${p.id}', now())`]
  })
  sql(`update users set locked = true where user_id = any(${uuids([...LOCKED])});
       insert into user_blocks (blocker_id, blocked_id, created_at) values ${rows.join(',')} on conflict do nothing;
       analyze users; analyze user_blocks;`)
  console.log(`${LOCKED.size} tài khoản bị khoá, ${rows.length} dòng chặn, đều là người đăng các bài mới nhất`)
}

// ---- Thịnh hành, số người (NFR-005) ----

// Phép đếm riêng của phép đo, viết theo N13: người đăng bài Công khai có thẻ, và người bày tỏ cảm xúc, bình luận, chia sẻ bài đó,
// trong 7 ngày, mỗi người một lần, không tính tài khoản bị khoá. Số trên API được phép cũ tối đa 5 phút, nên đúng khi nằm giữa
// số tính với mốc "bây giờ" (low) và mốc 5 phút trước (high): lúc này không còn ai ghi, chỉ có việc cũ rơi khỏi 7 ngày.
function counted() {
  const locked = sql('select user_id from users where locked;').split('\n').filter(Boolean)
  const rows = community(`with locked (id) as (select unnest(${uuids(locked)})),
    shown as (select id, author_id, created_at from posts p
      where visibility = 'PUBLIC' and published and not broken and not exists (select 1 from locked l where l.id = p.author_id)),
    acts (post_id, user_id, at) as (
      select id, author_id, created_at from shown
      union all select post_id, user_id, created_at from reactions where target_id = post_id
      union all select post_id, author_id, created_at from post_comments
      union all select shared_post_id, author_id, created_at from posts where shared_post_id is not null and published),
    latest as (select h.tag, a.user_id, max(a.at) as at
      from acts a join shown s on s.id = a.post_id join post_hashtags h on h.post_id = s.id
      where a.at > now() - interval '7 days 5 minutes' and not exists (select 1 from locked l where l.id = a.user_id)
      group by 1, 2)
    select tag, count(*) filter (where at > now() - interval '7 days'), count(*),
      sum(power(0.5, extract(epoch from now() - at) / 172800)),
      exists (select 1 from hashtag_moderations m where m.tag = latest.tag and m.hidden)
    from latest group by tag;`)
  return new Map(rows.split('\n').filter(Boolean).map((line) => {
    const [tag, low, high, score, hidden] = line.split('|')
    return [tag, { low: Number(low), high: Number(high), score: Number(score), hidden: hidden === 't' }]
  }))
}

// Cứ 10 người thì 1 người có 500 bạn và theo dõi 1.000 người, còn lại 5 đến 50 bạn; nửa số người có sở thích.
function seedPeople(people) {
  for (let from = 0; from < people.length; from += 50) {
    const some = people.slice(from, from + 50)
    const pairs = some.flatMap((p) => [...p.friends].map((other) => `('${p.id}'::uuid, '${other}'::uuid)`))
    sql(`insert into friendships (user_low, user_high, status, requested_by, request_id, created_at, accepted_at)
         select least(a, b), greatest(a, b), 'ACCEPTED', a, gen_random_uuid(), now(), now() from (values ${pairs.join(',')}) t (a, b)
         on conflict do nothing;`)
    const follows = some.flatMap((p) => [...p.follows].map((other) => `('${p.id}', '${other}', now())`))
    if (follows.length) sql(`insert into user_follows (follower_id, followee_id, created_at) values ${follows.join(',')} on conflict do nothing;`)
  }
  const fond = people.filter((p) => p.i % 2 === 0)
  const rows = (pick) => fond.map((p) => `('${p.id}', '${pick(p.i / 2)}')`).join(',')
  const styles = ['RELAXATION', 'ADVENTURE', 'CULTURE', 'FOOD', 'NATURE']
  sql(`insert into user_preferences (user_id) values ${fond.map((p) => `('${p.id}')`).join(',')} on conflict do nothing;
       insert into user_interests (user_id, interest) values ${rows((k) => MARK.interests[k % 2])} on conflict do nothing;
       insert into user_styles (user_id, style) values ${rows((k) => styles[k % styles.length])} on conflict do nothing;
       analyze friendships; analyze user_follows; analyze user_preferences;`)
  // Mỗi người đã bày tỏ cảm xúc ở 20 bài công khai gần đây: có tín hiệu và có bài "đã tương tác".
  community(`begin;
    insert into reactions (target_id, user_id, post_id, kind, created_at)
      select p.id, a.id, p.id, 'LOVE', now() - interval '1 hour'
      from unnest(${uuids(people.map((p) => p.id))}) with ordinality a (id, i)
      join (select id, row_number() over (order by created_at desc) - 1 as n from posts where visibility = 'PUBLIC' order by created_at desc limit 5000) p
        on p.n % 250 = a.i % 250
      on conflict do nothing;
    update posts p set love_count = r.n from (select target_id, count(*) n from reactions where kind = 'LOVE' group by 1) r where r.target_id = p.id;
    commit; analyze reactions;`)
}

// Chỉ mục phải đủ bài trước khi đo: chèn bằng SQL không phát event nên phải cho đọc lại toàn bộ.
async function indexed() {
  const want = Number(community('select count(*) from posts;'))
  const started = performance.now()
  const users = Number(sql('select count(*) from users;'))
  let missing = false
  for (const [alias, count] of [['posts', want], ['people', users]]) {
    if ((await copies(alias)) >= count) continue
    missing = true
    for (const index of Object.keys((await es('GET', `/_alias/${alias}`)) ?? {})) await es('DELETE', `/${index}`)
  }
  if (missing && env.REINDEX_COMMAND) command(env.REINDEX_COMMAND)
  for (;;) {
    const have = await copies('posts').catch(() => 0)
    const tags = await copies('hashtags').catch(() => 0)
    const known = await copies('people').catch(() => 0)
    const searching = have >= want && tags > 0 && known >= users && (await call(0, 'POST', '/api/search/posts', { q: 'hiemco', size: 1 })).status === 200
    if (searching) return console.log(`chỉ mục đủ ${have}/${want} bài, ${tags} hashtag, ${known}/${users} người sau ${((performance.now() - started) / 1000).toFixed(0)} giây`)
    if (performance.now() - started > 900_000) throw new Error(`sau 15 phút chỉ mục có ${have}/${want} bài, ${tags} hashtag, ${known}/${users} người (cần đặt REINDEX_COMMAND?)`)
    await sleep(3000)
  }
}

// ---- RAM, CPU từng phần ----

function sampler() {
  const used = {} // tên -> { ram (MB, cao nhất), cpu: [] phần trăm một lõi }
  const row = (name) => (used[name] ??= { ram: 0, cpu: [] })
  const processes = (env.MEASURE_PIDS ?? '').split(',').filter(Boolean).map((item) => item.split('='))
  const containers = (env.MEASURE_CONTAINERS ?? '').split(',').filter(Boolean)
  const last = {}
  let lowest = lib.freeMB()
  let asking = false
  const timer = setInterval(() => {
    lowest = Math.min(lowest, lib.freeMB())
    for (const [name, value] of processes) {
      try {
        const pid = /^\d+$/.test(value) ? value : readFileSync(value, 'utf8').trim()
        const stat = readFileSync(`/proc/${pid}/stat`, 'utf8')
        const fields = stat.slice(stat.lastIndexOf(')') + 2).split(' ')
        const ticks = Number(fields[11]) + Number(fields[12])
        const now = performance.now()
        // 100 tick một giây, nên tick mỗi giây chính là phần trăm một lõi.
        if (last[name]?.pid === pid) row(name).cpu.push((ticks - last[name].ticks) / ((now - last[name].at) / 1000))
        last[name] = { pid, ticks, at: now }
        row(name).ram = Math.max(row(name).ram, Number(/VmRSS:\s+(\d+)/.exec(readFileSync(`/proc/${pid}/status`, 'utf8'))[1]) / 1024)
      } catch { /* tiến trình đang khởi động lại */ }
    }
    if (!containers.length || asking) return
    asking = true
    execFile('docker', ['stats', '--no-stream', '--format', '{{.Name}}\t{{.MemUsage}}\t{{.CPUPerc}}', ...containers], (error, out) => {
      asking = false
      for (const line of error ? [] : out.trim().split('\n')) {
        const [name, memory, cpu] = line.split('\t')
        const size = memory.split('/')[0]
        row(name).ram = Math.max(row(name).ram, parseFloat(size) * (size.includes('GiB') ? 1024 : size.includes('KiB') ? 1 / 1024 : 1))
        row(name).cpu.push(parseFloat(cpu))
      }
    })
  }, 2000)
  return () => {
    clearInterval(timer)
    if (!processes.length && !containers.length) console.log('  RAM, CPU từng phần: không đo (chưa đặt MEASURE_PIDS, MEASURE_CONTAINERS)')
    for (const [name, { ram, cpu }] of Object.entries(used)) {
      const mean = cpu.reduce((a, b) => a + b, 0) / (cpu.length || 1)
      console.log(`  ${name}: RAM cao nhất ${ram.toFixed(0)} MB, CPU trung bình ${mean.toFixed(0)}%, cao nhất ${Math.max(0, ...cpu).toFixed(0)}% (của một lõi)`)
    }
    console.log(`  máy: RAM còn trống thấp nhất ${lowest.toFixed(0)} MB, ${cpus().length} CPU, chế độ nguồn ${lib.powerProfile()}`)
  }
}

// ---- Đo ----

async function main() {
  note('chữ của bài', MARK.post)
  note('hashtag', MARK.tag)
  note('từ khoá', MARK.search)
  MARK.interests.forEach((it) => note('sở thích', it))

  const total = N.scrollers + N.searchers
  const people = []
  await accounts(total, 'feed-m18-', async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
    const wide = i % 10 === 0
    const n = wide ? N.friends : Math.min(N.friends, 5 + ((i * 13) % 46))
    people[i] = {
      i,
      id: me.data.userId,
      friends: new Set(slice(AUTHORS, i * 37, n)),
      follows: new Set(wide ? slice(AUTHORS, i * 37 + n, N.follows) : []),
      cursor: null,
      pages: 0,
      seen: new Set(),
      free: 0,
    }
    // Chặn thì không còn là bạn hay đang theo dõi.
    for (const other of blocks(i)) {
      people[i].friends.delete(other)
      people[i].follows.delete(other)
    }
  })
  console.log(`${total} người đã đăng nhập`)
  seedPosts()
  seedPeople(people)
  seedBarred(people)
  await indexed()

  const rows = {}
  const add = (kind, { ms, status }, good) => {
    const row = (rows[kind] ??= { times: [], bad: {} })
    row.times.push(ms)
    if (!good) row.bad[status] = (row.bad[status] ?? 0) + 1
  }
  const wrong = {}
  const count = (what) => (wrong[what] = (wrong[what] ?? 0) + 1)
  const allowed = (p, post) => {
    const author = post.author.userId
    return author === p.id || post.visibility === 'PUBLIC' || (post.visibility === 'FRIENDS' && p.friends.has(author))
  }
  let checked = 0
  let asks = 0
  function checkPost(p, post) {
    checked++
    if (!allowed(p, post)) count('bài không được xem')
    if (LOCKED.has(post.author.userId)) count('bài của tài khoản bị khoá')
    if (blocks(p.i).includes(post.author.userId)) count('bài của người đang chặn nhau')
    if (post.publishing && post.author.userId !== p.id) count('thấy trạng thái đang đăng của người khác')
  }

  const lags = []
  let start
  const measuring = () => performance.now() >= start + N.warmup * 1000
  const end = () => start + (N.warmup + N.steady) * 1000

  async function page(p) {
    const first = !p.cursor
    if (first) Object.assign(p, { seen: new Set(), pages: 0 })
    const kind = measuring() ? 'bảng tin' : 'bảng tin lúc làm nóng'
    const answer = await call(p.i, 'GET', `/api/feed?size=10${first ? '' : `&cursor=${encodeURIComponent(p.cursor)}`}`)
    const good = answer.status === 200 && Array.isArray(answer.data?.items)
    add(kind, answer, good)
    if (!good) return void (p.cursor = null)
    for (const { post, followable } of answer.data.items) {
      checkPost(p, post)
      const author = post.author.userId
      if (followable === (author === p.id || p.friends.has(author) || p.follows.has(author))) count('nút Theo dõi sai')
      if (p.seen.has(post.id)) count('lặp trong một lần mở')
      p.seen.add(post.id)
    }
    p.cursor = ++p.pages < 5 ? answer.data.nextCursor : null
  }

  async function timed(p, kind, method, path, body) {
    const answer = await call(p.i, method, path, body)
    const good = answer.status === 200 && Array.isArray(answer.data?.items)
    if (measuring()) add(kind, answer, good)
    return good ? answer.data.items : []
  }

  async function suggestPeople(p, q) {
    asks++
    for (const { userId } of await timed(p, 'gợi ý người', 'POST', '/api/users/search', { q, page: 0, size: 5 })) {
      if (userId === p.id) count('tìm người ra chính mình')
      if (LOCKED.has(userId)) count('tìm người ra tài khoản bị khoá')
      if (blocks(p.i).includes(userId)) count('tìm người ra người đang chặn nhau')
    }
  }

  // Gõ ba lần (mỗi lần gợi ý người và hashtag như ô tìm), rồi Enter tìm bài.
  async function search(p, k) {
    const turn = (p.i + k) % 3
    const q = ['chuyến', 'hiemco', MARK.search][turn]
    const typed = ['Người đăng', 'f18tag1', MARK.search][turn]
    for (const prefix of [typed.slice(0, 2), typed.slice(0, 4), typed]) {
      await Promise.all([
        suggestPeople(p, prefix),
        timed(p, 'gợi ý hashtag', 'POST', '/api/search/hashtags', { q: prefix, limit: 3 }),
      ])
      await sleep(300)
    }
    const items = await timed(p, `tìm bài, từ ${['phổ biến', 'hiếm', 'không có'][turn]}`, 'POST', '/api/search/posts', { q, size: 10 })
    const seen = new Set()
    for (const post of items) {
      checkPost(p, post)
      const has = words(post.text)
      if (![...words(q)].every((w) => has.has(w))) count('kết quả tìm thiếu từ')
      if (seen.has(post.id)) count('lặp trong một trang tìm')
      seen.add(post.id)
    }
  }

  // Người p làm việc act mỗi N.period giây, bắt đầu lệch nhau.
  async function loop(p, offset, act) {
    for (let k = 0; ; k++) {
      const due = start + offset + k * N.period * 1000
      if (due >= end()) return
      const wait = due - performance.now()
      if (wait > 0) await sleep(wait)
      // Chỉ tính phần trễ của máy đo, không tính lúc còn đang chờ câu trả lời trước.
      lags.push(performance.now() - Math.max(due, p.free))
      await act(p, k)
      p.free = performance.now()
    }
  }

  const fresh = { posted: 0, failed: 0, late: 0, stuck: 0, unfindable: 0, times: [] }
  const searchers = people.slice(N.scrollers)
  async function publish(k) {
    const wait = start + (k * 1000) / N.newPerSecond - performance.now()
    if (wait > 0) await sleep(wait)
    lags.push(performance.now() - start - (k * 1000) / N.newPerSecond)
    const author = people[k % total]
    let other = searchers[k % searchers.length]
    if (other === author) other = searchers[(k + 1) % searchers.length]
    const word = `moi${STAMP}x${k}`
    const sent = performance.now()
    const answer = await call(author.i, 'POST', '/api/posts', { clientPostId: randomUUID(), text: `Bài mới ${word} ${MARK.post} #${MARK.tag}`, visibility: 'PUBLIC' })
    add('đăng bài', answer, answer.status === 201)
    if (answer.status !== 201) return void fresh.failed++
    fresh.posted++
    const id = answer.data.id
    while (performance.now() - sent < STUCK_MS) {
      const read = await call(other.i, 'GET', `/api/posts/${id}`)
      if (read.status === 200) {
        checkPost(other, read.data)
        const found = await call(other.i, 'POST', '/api/search/posts', { q: word, size: 10 })
        if (found.status !== 200) add('tìm bài vừa đăng', found, false)
        else if (!found.data.items.some((it) => it.id === id)) return void fresh.unfindable++
        else {
          const ms = performance.now() - sent
          fresh.times.push(ms)
          if (ms > LIVE_MS) fresh.late++
          return
        }
      } else if (read.status !== 404) add('đọc bài vừa đăng', read, false)
      await sleep(200)
    }
    fresh.late++
    fresh.stuck++
  }

  const stopSampling = sampler()
  const before = { posts: await written('posts'), hashtags: await written('hashtags'), people: await searched('people') }
  const result = await watched(async () => {
    start = performance.now()
    if (env.REREAD_COMMAND) command(env.REREAD_COMMAND)
    await Promise.all([
      ...people.slice(0, N.scrollers).map((p) => loop(p, (p.i * N.period * 1000) / N.scrollers, page)),
      ...searchers.map((p, j) => loop(p, (j * N.period * 1000) / N.searchers, search)),
      ...Array.from({ length: N.newPerSecond * (N.warmup + N.steady) }, (_, k) => publish(k)),
    ])
    return {}
  }, OWN_LAG_MS)
  const after = { posts: await written('posts'), hashtags: await written('hashtags'), people: await searched('people') }
  const [wantPosts, wantTags] = [N.posts, await copies('hashtags')]

  console.log(`đo ${N.steady} giây sau ${N.warmup} giây làm nóng (${N.scrollers} người lướt, ${N.searchers} người tìm, ${N.newPerSecond} bài mới một giây):`)
  let ok = true
  const verdict = (good, text) => {
    ok &&= good
    console.log(`  ${good ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${text}`)
  }
  for (const [kind, { times, bad }] of Object.entries(rows)) {
    const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
    const line = `${kind}: n=${times.length} ${quantiles(times)} lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)}`
    if (kind === 'bảng tin lúc làm nóng') console.log(`  (báo riêng, không tính) ${line}`)
    else verdict(p95(times) <= LIMIT_MS && errors < 0.01, `${line} (ngưỡng p95 ≤ ${LIMIT_MS}ms, lỗi < 1%)`)
  }
  for (const kind of ['bảng tin', 'tìm bài, từ phổ biến', 'tìm bài, từ hiếm', 'tìm bài, từ không có', 'gợi ý người', 'gợi ý hashtag', 'đăng bài']) {
    if (!rows[kind]) verdict(false, `${kind}: không có số đo`)
  }
  const inTime = fresh.times.filter((ms) => ms <= LIVE_MS).length / (fresh.posted || 1)
  verdict(fresh.posted > 0 && inTime >= 0.95, `người khác tìm được bài mới trong 2 giây: ${(inTime * 100).toFixed(1)}% của ${fresh.posted} bài; ${quantiles(fresh.times)}; chưa được sau 2 giây ${fresh.late}, gọi đăng hỏng ${fresh.failed}`)
  verdict(fresh.stuck === 0, `chưa hiện sau 60 giây: ${fresh.stuck}`)
  verdict(fresh.unfindable === 0, `hiện mà tìm không ra: ${fresh.unfindable}`)
  verdict(checked > 0 && !Object.keys(wrong).length, `đã soát ${checked} bài trả về, sai ${JSON.stringify(wrong)}`)
  const reread = after.posts - before.posts
  const recounted = after.hashtags - before.hashtags
  console.log(`  bản sao được ghi trong lúc đo: bài ${reread}, hashtag ${recounted}`)
  verdict(TRIAL || (reread >= wantPosts / 10 && recounted >= wantTags), 'trong lúc đo có đọc lại toàn bộ và đếm thịnh hành (NFR-003 đòi; chưa có thì đặt REREAD_COMMAND)')
  // Không có dòng này thì lượt đo có thể xanh nhờ đường dự phòng bằng SQL chứ không phải nhờ chỉ mục.
  verdict(asks > 0 && after.people - before.people >= asks * 0.99, `tìm người đi qua chỉ mục: ${after.people - before.people} lượt hỏi Elasticsearch cho ${asks} lần gõ`)
  stopSampling()

  // NFR-005: hộp thịnh hành và số người của khoảng 20 thẻ khớp database chậm nhất 5 phút sau lần ghi cuối.
  const stopped = performance.now()
  const sample = [MARK.tag, ...Array.from({ length: 19 }, (_, k) => `f18tag${k}`)]
  let asked = 0
  async function differences() {
    const want = counted()
    const off = []
    const right = (tag, people) => people >= (want.get(tag)?.low ?? 0) && people <= (want.get(tag)?.high ?? 0)
    const top = [...want].filter(([, it]) => !it.hidden && it.low >= 3)
      .sort(([a, x], [b, y]) => y.score - x.score || (a < b ? -1 : 1)).slice(0, 5).map(([tag]) => tag)
    const trending = await call(asked++ % total, 'GET', '/api/hashtags/trending')
    const shown = trending.data?.items ?? []
    if (trending.status !== 200 || shown.map((it) => it.tag).sort().join() !== [...top].sort().join()) {
      off.push(`thịnh hành ${trending.status} [${shown.map((it) => it.tag)}], đếm ra [${top}]`)
    }
    for (const it of shown) if (!right(it.tag, it.people)) off.push(`thịnh hành #${it.tag}: ${it.people}, đếm ra ${want.get(it.tag)?.low ?? 0}`)
    for (const tag of new Set([...sample, ...top])) {
      const answer = await call(asked++ % total, 'POST', '/api/search/hashtags', { q: tag, limit: 50 })
      const found = answer.data?.items?.find((it) => it.tag === tag)
      const people = found?.people ?? 0
      if (answer.status !== 200 || !right(tag, people)) off.push(`#${tag}: ${answer.status === 200 ? people : answer.status}, đếm ra ${want.get(tag)?.low ?? 0}`)
    }
    return off
  }
  for (;;) {
    const off = await differences()
    const seconds = (performance.now() - stopped) / 1000
    if (!off.length) {
      verdict(true, `thịnh hành và số người của ${sample.length} thẻ khớp database ${seconds.toFixed(0)} giây sau lần ghi cuối (ngưỡng ≤ 300)`)
      break
    }
    if (seconds > (TRIAL ? 10 : 300)) {
      verdict(false, `sau ${seconds.toFixed(0)} giây còn ${off.length} chỗ sai: ${off.slice(0, 5).join('; ')}`)
      break
    }
    await sleep(TRIAL ? 1000 : 15_000)
  }
  const lag = lags.length ? p95(lags) : 0
  console.log(`  máy đo: trễ nhịp gửi p95=${lag.toFixed(0)}ms`)
  const valid = lag <= OWN_LAG_MS && result.reliable
  if (TRIAL) console.log('TRIAL: số nhỏ, không phải bằng chứng')
  console.log(!valid ? 'KHÔNG HỢP LỆ: máy đo thiếu CPU' : ok ? 'ĐẠT' : 'KHÔNG ĐẠT')
  process.exit(!valid ? 3 : ok ? 0 : 1)
}

main().catch((e) => {
  console.error('hỏng giữa chừng:', e.stack)
  process.exit(1)
})
