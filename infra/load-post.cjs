// Đo tải và chịu lỗi của M17 (TC-008 phần đo, TC-033 tới TC-039). Node 22, không cần cài thêm gói nào; media và api cần ffmpeg.
//   feed: 200.000 bài của 10.000 người đăng; RATE×10 người (mặc định 1.000, tức RATE=100 trang một giây), mỗi người một trang 10
//         bài mỗi 10 giây, kéo tiếp vài trang rồi về đầu. Cứ 10 người thì 1 người có 500 bạn và theo dõi 1.000 người, 1 người
//         như EC-015 (người quen không có bài nào trong 2.000 bài mới nhất), 8 người có 5 đến 50 bạn. Trước khi đo xoá Circle
//         đang nhớ trong Redis; 10 giây đầu (khởi động nguội) báo riêng kèm số 503, rồi 60 giây ổn định. Đạt khi p95 ≤ 1 giây,
//         lỗi < 1% (chung và từng kiểu người), không trang nào có bài người xem không được thấy, sai thứ tự hay lặp, và trang
//         đầu của sáu người mẫu đúng như database. RATE=10 là phép đo nhỏ (TC-008), p95 quá 300 ms thì nhắc báo chủ dự án.
//         (TC-034, TC-008)
//   api: 500 người, sau một lượt khởi động, 60 giây xen kẽ bảng tin, đọc bài, đăng (có bài kèm ảnh tải thật), sửa, xoá, cảm xúc,
//        bình luận, trả lời, hashtag, chia sẻ lên trang và vào chat, thẻ bài, nhắn tin, chuông; mỗi người nghỉ 3 đến 7 giây nên
//        không chạm giới hạn. Đạt khi từng thao tác p95 ≤ 1 giây, lỗi < 1%; 409 và 404 do tranh chấp thật (việc trên thứ vừa bị
//        xoá) đếm riêng. Sau đó: số đếm bằng số dòng, không dòng mồ côi, không bài, bình luận nào mất hay sống lại. (TC-033)
//   hot: một bài 5.000 ký tự, chủ bài mở WebSocket; trong 60 giây 1.000 người mỗi người một cảm xúc và một bình luận (409
//        CONFLICT thì gửi lại một lần cùng mã), người khác đọc 10 trang bảng tin và nhắn 10 tin mỗi giây. Đạt khi mọi loại p95 ≤
//        1 giây, lỗi < 1%, số đếm bằng số dòng, chủ bài có đúng 2 dòng chưa đọc, việc thứ k hiện trên chuông p95 ≤ 2 giây sau
//        khi API trả lời (cả việc cuối), không quá 2 tín hiệu trong một giây bất kỳ. Cuối cùng xoá một bài có 10.000 cảm xúc và
//        10.000 bình luận (≤ 1 giây) trong khi bảng tin và chat vẫn chạy. (TC-035, NFR-005, NFR-006)
//   media: một mình trên stack. 5 bài mỗi bài một video 180 giây đang chờ; một ảnh của bài, một ảnh chat, một ảnh đại diện
//        12 megapixel, mỗi ảnh xem được trong 10 giây. Không còn video nào chờ khi ba ảnh xong thì KHÔNG HỢP LỆ. Phần phát
//        video trong 2 giây của TC-036 đo bằng trình duyệt, không ở đây. (TC-036)
//   relations: B vừa đọc bài chỉ bạn bè của A. Chặn và huỷ kết bạn mỗi việc 20 lần, hỏi lại mỗi 200 ms tới khi B nhận 404: p95
//        ≤ 2 giây tính từ lúc gửi yêu cầu. Chặn khi RabbitMQ ngừng, khoá tài khoản, bỏ theo dõi, bỏ chặn, kết bạn, theo dõi mỗi
//        việc một lần: tối đa 60 giây. Cần DOWN_RABBITMQ, UP_RABBITMQ. (TC-039, NFR-010)
//   outage: lần lượt dừng rồi bật lại user-service, Redis, RabbitMQ, notification-service, media-worker, CDN, RustFS, PostgreSQL
//        của community-service; làm các thao tác chính và so với bảng lỗi của thiết kế. Bật lại: chạy lại trong 60 giây, chuông
//        đủ và không lặp, mỗi bài đúng một dòng, file không kẹt; người lạ không lúc nào đọc được bài chỉ bạn bè; không câu trả
//        lời nào là 500. Lệnh lấy từ DOWN_<TÊN> và UP_<TÊN> (chạy bằng bash -c; lệnh UP trả về ngay cũng được, script chờ tối đa 60 giây), TÊN là
//        USER_SERVICE, REDIS, RABBITMQ, NOTIFICATION_SERVICE, MEDIA_WORKER, CDN, RUSTFS, POSTGRES_COMMUNITY. (TC-038, NFR-009)
// SCAN_VALUES=<file> (mọi lệnh, chủ yếu api): ghi chữ của bài, bình luận, hashtag, lời chia sẻ, tin chat, vài token để
// scan-logs.cjs tìm trong log. API của bài không nhận tên file nên không có tên file để đánh dấu.
// Mã thoát: 0 đạt, 1 không đạt, 2 gọi sai, 3 KHÔNG HỢP LỆ (máy đo quá chậm, hoặc hàng video trống).
// Tuỳ chọn chỉ cho phép siết: API_LIMIT_MS (1000), NOTIFY_LIMIT_MS (2000, cả chuông và chặn/huỷ kết bạn), SLOW_LIMIT_MS
// (60000, các việc đổi quan hệ còn lại), DELETE_LIMIT_MS (1000), PICTURE_LIMIT_S (10). TRIAL=yes chạy số nhỏ để thử script
// (không phải bằng chứng); TRIAL_KC_URL, TRIAL_API_URL (chỉ cùng TRIAL=yes): máy chủ giả.
// Script tạo tài khoản và ghi thẳng vào database: CHỈ chạy trên stack dùng xong bỏ (compose project riêng, `down -v` khi xong).
// feed, api, hot dùng chung dữ liệu 200.000 bài (chỉ chèn lần đầu). Nên chạy: feed, api, hot; media, relations, outage sau cùng.
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<postgres của user-service> COMMUNITY_DB_CONTAINER=<postgres của community-service> \
//   [REDIS_CONTAINER=<redis, chỉ feed cần>] node infra/load-post.cjs <feed|api|hot|media|relations|outage>
const { createHash, randomUUID } = require('node:crypto')
const { execFileSync, spawn } = require('node:child_process')
const { appendFileSync, existsSync, mkdirSync, readFileSync, renameSync } = require('node:fs')
const { cpus, homedir } = require('node:os')
const { join } = require('node:path')
const lib = require('./load-lib.cjs')
const { sleep, sql, pool, tokens, call, accounts, measure, watched, openSocket, quantiles, p95 } = lib

const env = process.env
const MODE = process.argv[2]
const TRIAL = env.TRIAL === 'yes'
const DEPENDENCIES = ['USER_SERVICE', 'REDIS', 'RABBITMQ', 'NOTIFICATION_SERVICE', 'MEDIA_WORKER', 'CDN', 'RUSTFS', 'POSTGRES_COMMUNITY']
const NEEDS = {
  feed: ['REDIS_CONTAINER'],
  api: [],
  hot: [],
  media: [],
  relations: ['DOWN_RABBITMQ', 'UP_RABBITMQ'],
  outage: DEPENDENCIES.flatMap((name) => [`DOWN_${name}`, `UP_${name}`]),
}
const missing = ['ADMIN_PASSWORD', 'USER_DB_CONTAINER', 'COMMUNITY_DB_CONTAINER', ...(NEEDS[MODE] ?? [])].filter((name) => !env[name])
const RATE = Number(env.RATE ?? (TRIAL ? 20 : 100))
if (env.LOADTEST_DISPOSABLE !== 'yes' || !NEEDS[MODE] || missing.length || !(Number.isInteger(RATE) && RATE > 0 && RATE <= 100)) {
  console.error(`Đặt LOADTEST_DISPOSABLE=yes, chọn lệnh: ${Object.keys(NEEDS).join(', ')}; còn thiếu: ${missing.join(', ') || 'không'}; RATE từ 1 đến 100.`)
  process.exit(2)
}

const tighten = (name, most) => Math.min(Number(env[name] ?? most), most)
const LIMIT_MS = tighten('API_LIMIT_MS', 1000)
const NOTIFY_LIMIT_MS = tighten('NOTIFY_LIMIT_MS', 2000)
const SLOW_LIMIT_MS = tighten('SLOW_LIMIT_MS', 60_000)
const DELETE_LIMIT_MS = tighten('DELETE_LIMIT_MS', 1000)
const PICTURE_LIMIT_S = tighten('PICTURE_LIMIT_S', 10)
// Máy đo chậm quá mức này (vòng lặp, hoặc gửi trễ nhịp) thì số đo không dùng được.
const OWN_LAG_MS = 100
const KINDS = ['LIKE', 'LOVE', 'HAHA', 'WOW', 'SAD', 'ANGRY']
const COUNTERS = KINDS.map((kind) => `${kind.toLowerCase()}_count`)

const community = (text) => sql(text, env.COMMUNITY_DB_CONTAINER, 'voyager_community')
const any = (list) => list[Math.floor(Math.random() * list.length)]
const uuids = (list) => `array[${list.map((id) => `'${id}'`).join(',')}]::uuid[]`
const verdict = (ok) => (ok ? 'ĐẠT ' : 'KHÔNG ĐẠT')
const machine = (lowest = lib.freeMB()) => `RAM còn trống ${lowest.toFixed(0)} MB, ${cpus().length} CPU, chế độ nguồn ${lib.powerProfile()}`
const note = (kind, value) => env.SCAN_VALUES && appendFileSync(env.SCAN_VALUES, `${kind}\t${value}\n`, { mode: 0o600 })

// Chuỗi đánh dấu: có dấu tiếng Việt và khoảng trắng để dạng mã hoá trên đường dẫn và trong JSON khác dạng thường.
const STAMP = Date.now()
const MARK = {
  post: `dấu vết bài ${STAMP}`,
  comment: `dấu vết bình luận ${STAMP}`,
  share: `dấu vết chia sẻ ${STAMP}`,
  chat: `dấu vết tin nhắn ${STAMP}`,
  tag: `Đánhdấu${STAMP}`,
}
function noteMarks() {
  note('chữ của bài', MARK.post)
  note('chữ bình luận', MARK.comment)
  note('lời chia sẻ', MARK.share)
  note('tin chat', MARK.chat)
  note('hashtag', MARK.tag)
  note('hashtag', MARK.tag.normalize('NFD').replace(/\p{M}/gu, '').replaceAll('Đ', 'D').toLowerCase())
}

const must = (answer, expected, what) => {
  if (answer.status !== expected) throw new Error(`${what} lỗi ${answer.status} ${answer.data?.code ?? ''}`)
  return answer.data
}

// ---- Người và dữ liệu ----

const ids = []
// Tài khoản <prefix><i>@example.test; ids[i] là userId của người i.
async function signIn(count, prefix) {
  const started = performance.now()
  await accounts(count, prefix, async (i) => {
    ids[i] = must(await call(i, 'GET', '/api/users/me'), 200, `hồ sơ người ${i}`).userId
  })
  console.log(`${count} người đăng nhập sau ${((performance.now() - started) / 1000).toFixed(0)} giây`)
}

// Cặp [a, b] là bạn (hoặc a theo dõi b).
const friends = (pairs) =>
  sql(`insert into friendships (user_low, user_high, status, requested_by, request_id, created_at, accepted_at)
       select least(a, b), greatest(a, b), 'ACCEPTED', a, gen_random_uuid(), now(), now()
       from (values ${pairs.map(([a, b]) => `('${a}'::uuid, '${b}'::uuid)`).join(',')}) t (a, b)
       on conflict do nothing;`)
const follows = (pairs) =>
  sql(`insert into user_follows (follower_id, followee_id, created_at) values ${pairs.map(([a, b]) => `('${a}', '${b}', now())`).join(',')}
       on conflict do nothing;`)

// Người đăng giả có mã cố định, nên các lệnh chạy sau dùng lại đúng dữ liệu đã chèn.
const fakeId = (name) => createHash('md5').update(name).digest('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
const DATA = TRIAL
  ? { authors: 200, quiet: 60, posts: 4000, old: 2100, friends: 20, follows: 40 }
  : { authors: 10_000, quiet: 1500, posts: 200_000, old: 20_000, friends: 500, follows: 1000 }
const AUTHORS = Array.from({ length: DATA.authors }, (_, n) => fakeId(`tai-post-author-${n}`))
const LOUD = AUTHORS.slice(0, DATA.authors - DATA.quiet)
// Người "vắng" chỉ quen những người này: họ không có bài nào trong DATA.old bài mới nhất.
const QUIET = AUTHORS.slice(DATA.authors - DATA.quiet)

function baseData() {
  sql(`insert into users (user_id, email, display_name, language, currency)
         select id, 'tacgia-' || id || '@example.test', 'Người đăng ' || n, 'vi', 'VND' from unnest(${uuids(AUTHORS)}) with ordinality a (id, n)
         on conflict do nothing;
       insert into usernames (username_key, user_id, display)
         select 'tg_' || substr(replace(id::text, '-', ''), 1, 20), id, 'tg_' || substr(replace(id::text, '-', ''), 1, 20)
         from unnest(${uuids(AUTHORS)}) a (id) on conflict do nothing;
       analyze users; analyze usernames;`)
  const have = Number(community(`select count(*) from posts where author_id = any(${uuids(AUTHORS)});`))
  if (have >= DATA.posts) return console.log(`dữ liệu nền đã có: ${have} bài`)
  if (have) throw new Error(`database có ${have} bài nền, cần đúng 0 hoặc ${DATA.posts}: cần stack mới`)
  const started = performance.now()
  // Bài n càng lớn càng cũ, cách nhau một phút. 5% chỉ mình, khoảng 20% bạn bè, còn lại công khai; 1% có hashtag.
  community(`begin;
    insert into posts (id, author_id, client_post_id, body, visibility, created_at)
      select gen_random_uuid(),
        a.ids[1 + case when n > ${DATA.old} and n % 6 = 0 then ${LOUD.length} + (n / 6) % ${QUIET.length} else (n * 7919::bigint) % ${LOUD.length} end],
        gen_random_uuid(), 'bai nen so ' || n || repeat(' du lich', 25) || case when n % 100 = 1 then ' #tainen' else '' end,
        case when n % 20 = 0 then 'ONLY_ME' when n % 4 = 0 then 'FRIENDS' else 'PUBLIC' end, now() - n * interval '1 minute'
      from (select ${uuids(AUTHORS)} as ids) a, generate_series(1, ${DATA.posts}) n;
    insert into post_hashtags (tag, post_id, created_at) select 'tainen', id, created_at from posts where body like '%#tainen';
    commit;
    analyze posts; analyze post_hashtags;`)
  console.log(`chèn ${DATA.posts} bài của ${DATA.authors} người trong ${((performance.now() - started) / 1000).toFixed(0)} giây`)
}

// Số đếm của bài và bình luận bằng số dòng, không dòng nào mồ côi.
function rowsMatch(label = 'database') {
  const sums = (alias) => `(${COUNTERS.map((c) => `${alias}.${c}`).join(', ')}) is distinct from (${KINDS.map((k) => `coalesce(r.${k.toLowerCase()}, 0)`).join(', ')})`
  const [posts, comments, orphans] = community(`with r as (select target_id, ${KINDS.map((k) => `count(*) filter (where kind = '${k}') as ${k.toLowerCase()}`).join(', ')} from reactions group by 1),
      c as (select post_id, count(*) n from post_comments group by 1),
      a as (select root_id, count(*) n from post_comments where root_id is not null group by 1),
      s as (select shared_post_id, count(*) n from posts where shared_post_id is not null and published group by 1)
    select
      (select count(*) from posts p left join r on r.target_id = p.id left join c on c.post_id = p.id left join s on s.shared_post_id = p.id
        where ${sums('p')} or p.comment_count <> coalesce(c.n, 0) or p.share_count <> coalesce(s.n, 0)),
      (select count(*) from post_comments p left join r on r.target_id = p.id left join a on a.root_id = p.id
        where ${sums('p')} or p.reply_count <> coalesce(a.n, 0)),
      (select count(*) from reactions x where not exists (select 1 from posts p where p.id = x.target_id) and not exists (select 1 from post_comments p where p.id = x.target_id))
      + (select count(*) from post_comments x where not exists (select 1 from posts p where p.id = x.post_id)
          or (x.root_id is not null and not exists (select 1 from post_comments p where p.id = x.root_id)))
      + (select count(*) from post_attachments x where (x.post_id is not null and not exists (select 1 from posts p where p.id = x.post_id))
          or (x.comment_id is not null and not exists (select 1 from post_comments p where p.id = x.comment_id)));`).split('|').map(Number)
  const ok = posts === 0 && comments === 0 && orphans === 0
  console.log(`  ${verdict(ok)} ${label}: bài có số đếm khác số dòng ${posts}, bình luận ${comments}, dòng mồ côi ${orphans}`)
  return ok
}
// Số mã trong list không có dòng nào (hoặc còn dòng, khi present = false).
const rowsOf = (table, column, list, present) =>
  list.length
    ? Number(community(`select count(*) from unnest(${uuids(list)}) t (id) where ${present ? 'not ' : ''}exists (select 1 from ${table} x where x.${column} = t.id);`))
    : 0

function report(label, times, bad, limit = LIMIT_MS) {
  const failed = Object.values(bad).reduce((a, b) => a + b, 0)
  const errors = times.length ? failed / times.length : 1
  const ok = times.length > 0 && p95(times) <= limit && errors < 0.01
  console.log(`  ${verdict(ok)} ${label}: n=${times.length} ${quantiles(times)} lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)} (ngưỡng p95 ≤ ${limit}ms, lỗi < 1%)`)
  return ok
}
const tally = () => ({ times: [], bad: {} })
const add = (row, ms, status, good) => {
  row.times.push(ms)
  if (!good) row.bad[status] = (row.bad[status] ?? 0) + 1
}

// Chạy từng việc đúng giờ, không chờ việc trước; trả độ trễ nhịp p95 của chính máy đo.
async function paced(events) {
  events.sort((a, b) => a.at - b.at)
  const start = performance.now()
  const late = []
  const running = []
  for (const { at, run } of events) {
    const wait = start + at - performance.now()
    if (wait > 0) await sleep(wait)
    late.push(performance.now() - start - at)
    running.push(run())
  }
  await Promise.all(running)
  return late.length ? p95(late) : 0
}
const every = (perSecond, seconds, run) => Array.from({ length: Math.round(perSecond * seconds) }, (_, n) => ({ at: (n * 1000) / perSecond, run: () => run(n) }))
function paceKept(lag) {
  console.log(`  máy đo: trễ nhịp gửi p95=${lag.toFixed(0)}ms${lag > OWN_LAG_MS ? ' — MÁY ĐO KHÔNG GIỮ ĐƯỢC NHỊP' : ''}`)
  return lag <= OWN_LAG_MS
}

// ---- feed (TC-034, TC-008) ----

async function feed() {
  const PERIOD = TRIAL ? 2 : 10
  const STEADY = TRIAL ? 6 : 60
  const PEOPLE = RATE * PERIOD
  // Theo số dư của i, nên đổi RATE không đổi kiểu của một tài khoản đã có.
  const kindOf = (i) => (i % 10 === 0 ? 'rộng' : i % 10 === 1 ? 'vắng' : 'thường')
  await signIn(PEOPLE, 'post-feed')
  baseData()
  const slice = (list, from, n) => Array.from({ length: n }, (_, k) => list[(from + k) % list.length])
  const people = ids.map((id, i) => {
    const kind = kindOf(i)
    const from = kind === 'vắng' ? QUIET : LOUD
    const n = kind === 'thường' ? Math.min(DATA.friends, 5 + ((i * 13) % 46)) : DATA.friends
    return {
      i, id, kind,
      friends: new Set(slice(from, i * 37, n)),
      follows: new Set(kind === 'thường' ? [] : slice(from, i * 37 + n, DATA.follows)),
      cursor: null, left: 0, seen: new Set(), at: 0, last: Infinity, free: 0,
    }
  })
  friends(people.flatMap((p) => [...p.friends].map((other) => [p.id, other])))
  follows(people.flatMap((p) => [...p.follows].map((other) => [p.id, other])))
  sql('analyze friendships; analyze user_follows;')

  // Nửa người quen của trang đầu đúng phải là gì (không ai ở đây đã tương tác nên chỉ còn mới nhất trước), hỏi thẳng database, cho hai người mỗi kiểu. Trong lệnh này không ai đăng thêm.
  const expected = new Map()
  for (const kind of ['rộng', 'vắng', 'thường']) {
    for (const p of people.filter((it) => it.kind === kind).slice(0, 2)) {
      expected.set(p.i, community(`select id from posts where (author_id = any(${uuids([...p.friends])}) and visibility in ('PUBLIC', 'FRIENDS'))
        or (author_id = any(${uuids([...p.follows])}) and visibility = 'PUBLIC') order by created_at desc, id desc limit 5;`).split('\n').filter(Boolean))
    }
  }

  const redis = (...args) => execFileSync('docker', ['exec', env.REDIS_CONTAINER, 'redis-cli', ...args], { encoding: 'utf8' })
  const keys = redis('--scan', '--pattern', 'community:circle:*').split('\n').filter(Boolean)
  for (let from = 0; from < keys.length; from += 500) redis('DEL', ...keys.slice(from, from + 500))
  console.log(`xoá ${keys.length} Circle đang nhớ; ${PEOPLE} người, ${RATE} trang một giây; ${machine()}`)

  const cold = tally()
  const steady = { rộng: tally(), vắng: tally(), thường: tally() }
  const wrong = {}
  const count = (what) => (wrong[what] = (wrong[what] ?? 0) + 1)
  let checked = 0
  let lowest = lib.freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, lib.freeMB())), 1000)

  async function page(p, row) {
    const cursor = p.cursor
    if (!cursor) Object.assign(p, { seen: new Set(), at: 0, last: Infinity, left: 1 + Math.floor(Math.random() * 5) })
    const { ms, status, data } = await call(p.i, 'GET', `/api/feed?size=10${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ''}`)
    const good = status === 200 && Array.isArray(data?.items)
    add(row, ms, status, good)
    if (!good) return void (p.cursor = null)
    for (const { post, followable } of data.items) {
      const author = post.author.userId
      const mine = author === p.id
      const known = p.friends.has(author) || p.follows.has(author)
      if (followable ? mine || known || post.visibility !== 'PUBLIC' : !(mine || known)) count('sai phần')
      // Xen kẽ một bài người quen, một bài đề xuất, bắt đầu bằng người quen (N1); cả hai bên ở đây đều không cạn.
      if (followable !== (p.at++ % 2 === 1)) count('sai xen kẽ')
      if (!mine && (post.visibility === 'ONLY_ME' || (post.visibility === 'FRIENDS' && !p.friends.has(author)))) count('không được xem')
      // Chỉ nửa người quen xếp theo giờ đăng (N2); nửa đề xuất xếp theo điểm.
      if (!followable) {
        const at = Date.parse(post.createdAt)
        if (at > p.last) count('sai thứ tự')
        p.last = at
      }
      if (p.seen.has(post.id)) count('lặp')
      p.seen.add(post.id)
    }
    const first = !cursor && expected.get(p.i)
    if (first) {
      checked++
      const got = data.items.filter((it) => !it.followable).map((it) => it.post.id).slice(0, first.length)
      if (got.join() !== first.join()) count('trang đầu khác database')
    }
    p.cursor = --p.left > 0 ? data.nextCursor : null
  }

  const lags = []
  const result = await watched(async () => {
    const start = performance.now()
    await Promise.all(people.map(async (p) => {
      for (let k = 0; ; k++) {
        const due = start + (p.i * 1000) / RATE + k * PERIOD * 1000
        if (due >= start + (PERIOD + STEADY) * 1000) return
        const wait = due - performance.now()
        if (wait > 0) await sleep(wait)
        // Chỉ tính phần trễ của máy đo, không tính lúc còn đang chờ câu trả lời trước.
        lags.push(performance.now() - Math.max(due, p.free))
        await page(p, k ? steady[p.kind] : cold)
        p.free = performance.now()
      }
    }))
    return {}
  }, OWN_LAG_MS)
  clearInterval(memory)

  const unavailable = cold.bad[503] ?? 0
  console.log(`khởi động nguội (${PEOPLE} người trong ${PERIOD} giây, báo riêng, không tính đạt): n=${cold.times.length} ${quantiles(cold.times)} mã lỗi ${JSON.stringify(cold.bad)}`)
  console.log(`  503 lúc khởi động nguội: ${unavailable}${unavailable ? ' — BÁO CHỦ DỰ ÁN' : ''}`)
  console.log(`ổn định ${STEADY} giây:`)
  const all = tally()
  for (const row of Object.values(steady)) {
    all.times.push(...row.times)
    for (const [status, n] of Object.entries(row.bad)) all.bad[status] = (all.bad[status] ?? 0) + n
  }
  let ok = report('GET /api/feed, mọi người', all.times, all.bad)
  for (const [kind, row] of Object.entries(steady)) {
    ok = report(`GET /api/feed, người ${kind}`, row.times, row.bad) && ok
    if (RATE < 100 && row.times.length && p95(row.times) > 300) console.log(`  p95 người ${kind} quá 300 ms (TC-008) — BÁO CHỦ DỰ ÁN`)
  }
  const clean = !Object.keys(wrong).length && checked > 0
  console.log(`  ${verdict(clean)} nội dung các trang (cả lúc nguội): trang đầu đã đối chiếu database ${checked}, bài sai ${JSON.stringify(wrong)}`)
  console.log(`  ${machine(lowest)}`)
  const kept = paceKept(p95(lags))
  return { ok: ok && clean, valid: kept && result.reliable }
}

// ---- Ảnh, video dùng cho api và media ----

const CLIPS = env.CLIPS || join(homedir(), '.cache', 'voyager-load-clips')
// Cùng tên và cách tạo với load-chat.cjs video, nên hai script dùng chung file đã tạo.
function made(name, args) {
  const path = join(CLIPS, name)
  if (!existsSync(path)) {
    mkdirSync(CLIPS, { recursive: true })
    const part = join(CLIPS, `tao-do-${name}`)
    console.log(`tạo ${path}`)
    execFileSync('ffmpeg', ['-y', '-nostdin', '-v', 'error', ...args, part])
    renameSync(part, path)
  }
  return readFileSync(path)
}
const clip = (seconds) => made(`clip-${seconds}s.mp4`, ['-f', 'lavfi', '-i', `testsrc2=size=1920x1080:rate=30:duration=${seconds}`,
  '-f', 'lavfi', '-i', `sine=frequency=440:duration=${seconds}`, '-vf', 'noise=alls=12:allf=t', '-c:v', 'libx264', '-preset', 'veryfast',
  '-b:v', '3500k', '-maxrate', '3500k', '-bufsize', '7000k', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-shortest'])
const still = (name, size) => made(name, ['-f', 'lavfi', '-i', `testsrc2=size=${size}:duration=1`, '-frames:v', '1', '-q:v', '5'])

// Gọi ra ngoài gateway: kho file, theo link đã ký.
async function direct(url, init, timeout = 15_000) {
  const start = performance.now()
  let status = 0
  try {
    const r = await fetch(url, { ...init, signal: AbortSignal.timeout(timeout) })
    await r.arrayBuffer()
    status = r.status
  } catch { /* status 0: mất kết nối hoặc quá hạn */ }
  return { ms: performance.now() - start, status }
}
const put = async (url, body, type) => must(await direct(url, { method: 'PUT', headers: { 'Content-Type': type }, body }, 300_000), 200, 'tải file lên kho')
// path: /api/posts hoặc /api/conversations/{id}. Trả attachmentId đã tải lên.
async function upload(i, path, kind, contentType, body) {
  const [slot] = must(await call(i, 'POST', `${path}/attachments`, { files: [{ kind, contentType, size: body.length }] }), 201, 'xin link tải').items
  await put(slot.uploadUrl, body, contentType)
  return slot.attachmentId
}
// Bài mới và bản sửa chờ chỉ mục (N28, N30): người đăng hỏi tới khi hiện. Trả null khi bị huỷ, đã xoá hoặc quá 30 giây.
async function settled(i, data) {
  for (const end = Date.now() + 30_000; data.publishing; ) {
    if (!['PUBLISHING', 'SAVING'].includes(data.publishing.state) || Date.now() > end) return null
    await sleep(500)
    const answer = await call(i, 'GET', `/api/posts/${data.id}`)
    if (answer.status === 404) return null
    if (answer.status === 200) data = answer.data
  }
  return data
}
// Trả bài đã hiện; sentAt là lúc API trả lời lần đăng.
async function createPost(i, fields) {
  const sent = must(await call(i, 'POST', '/api/posts', { clientPostId: randomUUID(), text: '', visibility: 'FRIENDS', ...fields }), 201, 'đăng bài')
  const sentAt = performance.now()
  const data = await settled(i, sent)
  if (!data) throw new Error('bài đăng không hiện được')
  return { ...data, sentAt }
}
async function openDirect(i, other) {
  return must(await call(i, 'POST', '/api/conversations/direct', { userId: ids[other] }), 200, 'mở cuộc trò chuyện').id
}

// ---- api (TC-033) ----

async function api() {
  const PEOPLE = TRIAL ? 20 : 500
  const SECONDS = TRIAL ? 40 : 60
  const picture = still('picture-nho.jpg', '640x480')
  await signIn(PEOPLE, 'post-api')
  tokens.slice(0, 3).forEach((token) => note('token', token))
  baseData()
  // Ai cũng là bạn của năm người kế tiếp và theo dõi năm người đăng giả.
  friends(ids.flatMap((id, i) => [1, 2, 3, 4, 5].map((k) => [id, ids[(i + k) % PEOPLE]])))
  follows(ids.flatMap((id, i) => [0, 1, 2, 3, 4].map((k) => [id, LOUD[(i * 5 + k) % LOUD.length]])))

  // Bài đã biết: { id, author (số người), version, visibility, files, comments }.
  const posts = new Map()
  const byAuthor = ids.map(() => [])
  const know = (author, data, files = []) => {
    const post = { id: data.id, author, version: data.version, visibility: data.visibility, files, comments: [] }
    posts.set(post.id, post)
    byAuthor[author].push(post)
    return post
  }
  const seeded = ids.flatMap((_, i) => [0, 1, 2, 3, 4].map((k) => ({ id: randomUUID(), author: i, visibility: k % 2 ? 'FRIENDS' : 'PUBLIC', version: 1 })))
  community(`insert into posts (id, author_id, client_post_id, body, visibility, created_at) values
    ${seeded.map((p, n) => `('${p.id}', '${ids[p.author]}', gen_random_uuid(), 'bai cua nguoi do tai ${n}', '${p.visibility}', now() - interval '${n + 1} seconds')`).join(',')};`)
  seeded.forEach((p) => know(p.author, p))

  const chats = []
  await pool(PEOPLE, 10, async (i) => (chats[i] = await openDirect(i, (i + 1) % PEOPLE)))
  console.log('khởi động: mỗi người một lượt bảng tin, chuông, danh sách chat (không tính)')
  await pool(PEOPLE, 20, async (i) => {
    for (const path of ['/api/feed', '/api/notifications', '/api/conversations']) must(await call(i, 'GET', path), 200, `khởi động ${path}`)
  })

  // Việc trên thứ vừa bị xoá có thể trả 404, hai giao dịch chờ nhau trả 409: đó là tranh chấp thật, đếm riêng.
  const gone = new Set()
  const races = {}
  const cursors = []
  const queue = ids.map(() => [])
  const createdPosts = []
  const createdComments = []
  const seenRows = new Set()
  // Bài, bản sửa còn đang chờ chỉ mục; chỉ sau đó người khác mới thao tác lên bài.
  const waits = []
  let neverLive = 0
  const whenLive = (i, data, then) =>
    waits.push(settled(i, data).then((live) => (live ? then(live) : gone.has(data.id) || neverLive++)))

  function op(i, name, method, path, body, expected, { touch = [], ok } = {}) {
    const send = async () => {
      seenRows.add(name)
      const answer = await call(i, method, path, body)
      if (answer.status === expected) ok?.(answer.data)
      else if (answer.status === 409 || (answer.status === 404 && touch.some((id) => gone.has(id)))) {
        const key = `${answer.status} ${answer.data?.code ?? ''}`
        races[key] = (races[key] ?? 0) + 1
        return { ...answer, status: expected }
      }
      return answer
    }
    return [name, method, path, undefined, [expected], send]
  }
  // Bạn (hai phía của vòng) và chính mình: bài nào của họ ở đây cũng công khai hoặc bạn bè, nên đều xem được.
  const around = (i) => (i + Math.floor(Math.random() * 11) - 5 + PEOPLE) % PEOPLE
  const target = (i) => any([byAuthor[around(i)], byAuthor[i]].find((list) => list.length) ?? [...posts.values()])
  const commented = (i) => {
    for (let n = 0; n < 20; n++) {
      const post = target(i)
      if (post?.comments.length) return { post, comment: any(post.comments) }
    }
  }
  const ownComment = (i) => {
    const mine = createdComments.filter((it) => it.author === i && !gone.has(it.id))
    return mine.length ? any(mine) : undefined
  }
  const drop = (list, item) => {
    const at = list.indexOf(item)
    if (at >= 0) list.splice(at, 1)
  }
  const forgetComments = (post, list) => {
    for (const comment of list) {
      gone.add(comment.id)
      drop(post.comments, comment)
    }
  }

  const feedPage = (i, next) => {
    const cursor = next ? cursors[i] : undefined
    cursors[i] = undefined
    return op(i, cursor ? 'GET bảng tin trang sau' : 'GET bảng tin', 'GET', `/api/feed${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ''}`, undefined, 200, { ok: (data) => (cursors[i] = data.nextCursor) })
  }
  const newPost = (i, attachmentId) => {
    const visibility = any(['PUBLIC', 'FRIENDS'])
    const body = { clientPostId: randomUUID(), text: `${MARK.post} #${MARK.tag}`, visibility, attachmentIds: attachmentId ? [attachmentId] : [] }
    return op(i, attachmentId ? 'POST đăng bài kèm ảnh' : 'POST đăng bài', 'POST', '/api/posts', body, 201, {
      ok: (data) => {
        createdPosts.push(data.id)
        whenLive(i, data, (live) => know(i, live, body.attachmentIds))
      },
    })
  }
  const pictured = (i) =>
    op(i, 'POST xin link tải', 'POST', '/api/posts/attachments', { files: [{ kind: 'IMAGE', contentType: 'image/jpeg', size: picture.length }] }, 201, {
      ok: ({ items: [slot] }) => {
        queue[i].push(() => ['PUT tải ảnh lên kho', 'PUT', slot.uploadUrl, undefined, [200], async () => {
          seenRows.add('PUT tải ảnh lên kho')
          const answer = await direct(slot.uploadUrl, { method: 'PUT', headers: { 'Content-Type': 'image/jpeg' }, body: picture })
          if (answer.status === 200) queue[i].push(() => newPost(i, slot.attachmentId))
          return answer
        }])
      },
    })
  const edit = (i) => {
    const idle = byAuthor[i].filter((it) => !it.saving)
    if (!idle.length) return
    const post = any(idle)
    const body = { version: post.version, text: `${MARK.post} đã sửa #${MARK.tag}`, visibility: post.visibility, attachmentIds: post.files, mentions: [] }
    post.saving = true
    const [name, method, path, , expected, send] = op(i, 'PUT sửa bài', 'PUT', `/api/posts/${post.id}`, body, 200, {
      touch: [post.id],
      ok: (data) => whenLive(i, data, (live) => Object.assign(post, { version: live.version, saving: false })),
    })
    // Sửa không thành thì bài vẫn sửa tiếp được.
    return [name, method, path, undefined, expected, async () => {
      const answer = await send()
      if (answer.data?.id !== post.id) post.saving = false
      return answer
    }]
  }
  const remove = (i) => {
    // Giữ lại vài bài để người khác còn chỗ tương tác.
    if (byAuthor[i].length < 3) return
    const post = any(byAuthor[i])
    drop(byAuthor[i], post)
    posts.delete(post.id)
    gone.add(post.id)
    forgetComments(post, [...post.comments])
    return op(i, 'DELETE xoá bài', 'DELETE', `/api/posts/${post.id}`, undefined, 204)
  }
  const onPost = (name, method, suffix, body, expected) => (i) => {
    const post = target(i)
    return op(i, name, method, `/api/posts/${post.id}${suffix}`, body?.(), expected, { touch: [post.id] })
  }
  const comment = (i, reply) => {
    const found = reply ? commented(i) : undefined
    if (reply && !found) return
    const post = found?.post ?? target(i)
    const root = found && (found.comment.rootId ?? found.comment.id)
    const body = { clientCommentId: randomUUID(), text: MARK.comment, ...(found && { replyToId: found.comment.id }) }
    return op(i, reply ? 'POST trả lời bình luận' : 'POST bình luận', 'POST', `/api/posts/${post.id}/comments`, body, 201, {
      touch: [post.id, root, found?.comment.id],
      ok: (data) => {
        const written = { id: data.id, rootId: data.rootId, version: data.version, author: i, post }
        createdComments.push(written)
        if (gone.has(post.id) || gone.has(written.rootId)) gone.add(written.id)
        else post.comments.push(written)
      },
    })
  }
  const onComment = (name, method, suffix, body, expected) => (i) => {
    const found = commented(i)
    if (!found) return
    const { post, comment: it } = found
    return op(i, name, method, `/api/comments/${it.id}${suffix}`, body?.(), expected, { touch: [post.id, it.id, it.rootId] })
  }
  const editComment = (i) => {
    const it = ownComment(i)
    if (!it) return
    const body = { version: it.version, text: `${MARK.comment} đã sửa`, mentions: [] }
    return op(i, 'PUT sửa bình luận', 'PUT', `/api/comments/${it.id}`, body, 200, { touch: [it.id, it.post.id, it.rootId], ok: (data) => (it.version = data.version) })
  }
  const deleteComment = (i) => {
    const it = ownComment(i)
    if (!it) return
    forgetComments(it.post, [it, ...it.post.comments.filter((other) => other.rootId === it.id)])
    return op(i, 'DELETE xoá bình luận', 'DELETE', `/api/comments/${it.id}`, undefined, 204, { touch: [it.post.id, it.rootId] })
  }
  const sharePage = (i) => {
    const original = target(i)
    const body = { clientPostId: randomUUID(), text: MARK.share, visibility: 'FRIENDS', sharedPostId: original.id }
    return op(i, 'POST chia sẻ lên trang', 'POST', '/api/posts', body, 201, { touch: [original.id], ok: (data) => {
      createdPosts.push(data.id)
      whenLive(i, data, () => {})
    } })
  }
  const shareChat = (i) => {
    // Người nhận là bạn (i + 1); bài có thể không thuộc quyền của họ, thẻ khi đó báo không xem được.
    const post = target(i)
    const body = { clientMessageId: randomUUID(), text: MARK.share, sharedPostId: post.id }
    return op(i, 'POST chia sẻ vào chat', 'POST', `/api/conversations/${chats[i]}/messages`, body, 201, { touch: [post.id] })
  }
  const mine = (name, method, path, body, expected) => (i) => op(i, name, method, path(i), body?.(), expected)

  // [tỷ trọng, việc]. Việc chưa làm được (chưa có gì để sửa, xoá) thì lượt đó đọc bảng tin.
  const MIX = [
    [20, (i) => feedPage(i, false)],
    [6, (i) => feedPage(i, true)],
    [9, onPost('GET một bài', 'GET', '', undefined, 200)],
    [3, (i) => op(i, 'GET bài của một người', 'GET', `/api/posts?authorId=${ids[around(i)]}`, undefined, 200)],
    [4, (i) => newPost(i)],
    [2, pictured],
    [2, edit],
    [1, remove],
    [9, onPost('PUT cảm xúc bài', 'PUT', '/reaction', () => ({ kind: any(KINDS) }), 200)],
    [3, onPost('DELETE cảm xúc bài', 'DELETE', '/reaction', undefined, 200)],
    [2, onPost('GET người bày tỏ', 'GET', '/reactions', undefined, 200)],
    [6, (i) => comment(i, false)],
    [3, (i) => comment(i, true)],
    [6, onPost('GET bình luận', 'GET', '/comments', undefined, 200)],
    [2, onComment('GET câu trả lời', 'GET', '/replies', undefined, 200)],
    [3, onComment('PUT cảm xúc bình luận', 'PUT', '/reaction', () => ({ kind: any(KINDS) }), 200)],
    [1, editComment],
    [1, deleteComment],
    [1, onPost('POST tìm người nhắc', 'POST', '/people', () => ({ q: 'tai' }), 200)],
    [4, (i) => op(i, 'POST trang hashtag', 'POST', '/api/hashtags/posts', { tag: any([MARK.tag, 'tainen']) }, 200)],
    [2, sharePage],
    [2, shareChat],
    [3, (i) => op(i, 'GET thẻ bài', 'GET', `/api/posts/cards?ids=${[target(i), target(i), target(i)].map((p) => p.id).join(',')}`, undefined, 200)],
    [5, mine('POST gửi tin', 'POST', (i) => `/api/conversations/${chats[i]}/messages`, () => ({ clientMessageId: randomUUID(), text: MARK.chat }), 201)],
    [3, mine('GET tin nhắn', 'GET', (i) => `/api/conversations/${chats[i]}/messages`, undefined, 200)],
    [4, mine('GET chuông', 'GET', () => '/api/notifications', undefined, 200)],
    [3, mine('GET số chưa đọc', 'GET', () => '/api/notifications/unread-count', undefined, 200)],
  ]
  const TOTAL = MIX.reduce((sum, [share]) => sum + share, 0)
  function nextAction(i) {
    if (queue[i].length) return queue[i].shift()()
    let roll = Math.random() * TOTAL
    const [, act] = MIX.find(([share]) => (roll -= share) < 0)
    return act(i) ?? feedPage(i, false)
  }

  const load = await watched(async () => ({
    ok: await measure(`${PEOPLE} người, nghỉ 3-7 giây, ${SECONDS} giây (ngưỡng p95 ≤ ${LIMIT_MS}ms)`, SECONDS, { active: PEOPLE, nextAction, limitMs: LIMIT_MS }),
  }), OWN_LAG_MS)
  await Promise.all(waits)
  console.log(`  ${verdict(!neverLive)} bài hoặc bản sửa bị huỷ, hoặc sau 30 giây chưa hiện: ${neverLive}`)
  console.log(`  tranh chấp thật (được phép, không tính lỗi): ${JSON.stringify(races)}`)
  console.log(`  đã đăng ${createdPosts.length} bài, ${createdComments.length} bình luận; ${machine()}`)
  const EXPECTED_ROWS = ['GET bảng tin', 'GET một bài', 'POST đăng bài', 'POST đăng bài kèm ảnh', 'PUT sửa bài', 'DELETE xoá bài', 'PUT cảm xúc bài',
    'PUT cảm xúc bình luận', 'POST bình luận', 'POST trả lời bình luận', 'POST trang hashtag', 'POST chia sẻ lên trang', 'POST chia sẻ vào chat', 'GET thẻ bài', 'POST gửi tin', 'GET chuông']
  const unseen = EXPECTED_ROWS.filter((name) => !seenRows.has(name))
  if (unseen.length) console.log(`  ${TRIAL ? 'chưa' : 'KHÔNG ĐẠT: chưa'} có lượt nào của: ${unseen.join(', ')}`)

  let stuck = 0
  for (const end = Date.now() + 30_000; ; await sleep(1000)) {
    stuck = Number(community(`select count(*) from post_attachments where status = 'PROCESSING';`))
    if (!stuck || Date.now() > end) break
  }
  const lostPosts = rowsOf('posts', 'id', createdPosts.filter((id) => !gone.has(id)), true)
  const lostComments = rowsOf('post_comments', 'id', createdComments.map((it) => it.id).filter((id) => !gone.has(id)), true)
  const alive = rowsOf('posts', 'id', [...gone], false) + rowsOf('post_comments', 'id', [...gone], false)
  const kept = lostPosts === 0 && lostComments === 0 && alive === 0 && stuck === 0 && createdPosts.length > 0 && createdComments.length > 0
  console.log(`  ${verdict(kept)} bài đã trả 201 mà không có dòng ${lostPosts}, bình luận ${lostComments}; đã xoá mà còn dòng ${alive}; file còn PROCESSING sau 30 giây ${stuck}`)
  const counted = rowsMatch()
  return { ok: load.ok && kept && counted && !neverLive && (TRIAL || !unseen.length), valid: load.reliable }
}

// ---- hot (TC-035, NFR-005, NFR-006) ----

async function hot() {
  const PEOPLE = TRIAL ? 30 : 1000
  const OTHERS = TRIAL ? 6 : 100
  const SECONDS = TRIAL ? 12 : 60
  const PER_SECOND = TRIAL ? 3 : 10
  const BIG = TRIAL ? 200 : 10_000
  const author = PEOPLE + OTHERS
  await signIn(author + 1, 'post-hot')
  baseData()
  const other = (n) => PEOPLE + (n % OTHERS)
  friends(Array.from({ length: OTHERS }, (_, n) => [ids[other(n)], ids[other(n + 1)]]))
  follows(Array.from({ length: OTHERS }, (_, n) => [ids[other(n)], LOUD[n % LOUD.length]]))
  const chats = []
  await pool(OTHERS, 10, async (n) => (chats[n] = await openDirect(other(n), other(n + 1))))
  const text = `${MARK.post} `.padEnd(5000, 'đ')
  const post = await createPost(author, { text, visibility: 'PUBLIC' })
  // Ai cũng mở bài trước khi tương tác.
  await pool(PEOPLE, 20, async (i) => must(await call(i, 'GET', `/api/posts/${post.id}`), 200, 'mở bài'))

  const frames = []
  let closed = false
  let stopping = false
  const { ticket } = must(await call(author, 'POST', '/api/notifications/ws-tickets'), 201, 'xin vé')
  const { socket, opened } = openSocket(ticket, {
    message({ type, data }, at) {
      if (type === 'notification.created' && data.postId === post.id) frames.push({ at, kind: data.kind, people: data.peopleCount, id: data.id })
    },
    close() { if (!stopping) closed = true },
  })
  await opened

  let feedRow = tally()
  let chatRow = tally()
  const background = (seconds) => [
    ...every(PER_SECOND, seconds, async (n) => {
      const { ms, status } = await call(other(n), 'GET', '/api/feed')
      add(feedRow, ms, status, status === 200)
    }),
    ...every(PER_SECOND, seconds, async (n) => {
      const { ms, status } = await call(other(n), 'POST', `/api/conversations/${chats[n % OTHERS]}/messages`, { clientMessageId: randomUUID(), text: MARK.chat })
      add(chatRow, ms, status, status === 201)
    }),
  ]

  const reactions = tally()
  const comments = tally()
  // Lúc từng việc được API trả lời, theo loại dòng chuông.
  const answered = { POST_REACTION: [], POST_COMMENT: [] }
  const commentIds = []
  let conflicts = 0
  async function act(row, kind, expected, i, method, path, body) {
    let answer = await call(i, method, path, body)
    let { ms } = answer
    if (answer.status === 409 && answer.data?.code === 'CONFLICT') {
      conflicts++
      answer = await call(i, method, path, body)
      ms += answer.ms
    }
    const good = expected.includes(answer.status)
    add(row, ms, answer.status, good)
    if (!good) return
    answered[kind].push(performance.now())
    if (kind === 'POST_COMMENT') commentIds.push(answer.data.id)
  }
  const spread = () => Math.random() * SECONDS * 1000
  const events = [
    ...Array.from({ length: PEOPLE }, (_, i) => ({ at: spread(), run: () => act(reactions, 'POST_REACTION', [200], i, 'PUT', `/api/posts/${post.id}/reaction`, { kind: any(KINDS) }) })),
    ...Array.from({ length: PEOPLE }, (_, i) => {
      const body = { clientCommentId: randomUUID(), text: `${MARK.comment} ${i}` }
      return { at: spread(), run: () => act(comments, 'POST_COMMENT', [201, 200], i, 'POST', `/api/posts/${post.id}/comments`, body) }
    }),
    ...background(SECONDS),
  ]
  console.log(`${PEOPLE} người, một cảm xúc và một bình luận mỗi người trong ${SECONDS} giây vào bài ${[...text].length} ký tự; ${machine()}`)
  let lowest = lib.freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, lib.freeMB())), 1000)
  let lag = 0
  const load = await watched(async () => {
    lag = await paced(events)
    return {}
  }, OWN_LAG_MS)
  // Chờ chuông tới đủ, rồi thêm chút để bắt tín hiệu thừa.
  const complete = () => Object.entries(answered).every(([kind, list]) => frames.some((f) => f.kind === kind && f.people >= list.length))
  for (const end = Date.now() + 15_000; Date.now() < end && !complete(); ) await sleep(100)
  await sleep(3000)

  let ok = report('PUT cảm xúc', reactions.times, reactions.bad)
  ok = report('POST bình luận', comments.times, comments.bad) && ok
  ok = report('GET bảng tin của người khác', feedRow.times, feedRow.bad) && ok
  ok = report('POST tin chat của người khác', chatRow.times, chatRow.bad) && ok
  console.log(`  409 CONFLICT đã gửi lại: ${conflicts}`)

  // Việc thứ k được trả lời hiện trên chuông ở tín hiệu đầu tiên đếm từ k người trở lên.
  for (const [kind, list] of Object.entries(answered)) {
    list.sort((a, b) => a - b)
    const shown = frames.filter((f) => f.kind === kind)
    let next = 0
    const took = list.map((at, k) => {
      while (next < shown.length && shown[next].people < k + 1) next++
      return next < shown.length ? Math.max(0, shown[next].at - at) : Infinity
    })
    const last = took.at(-1) ?? Infinity
    const inTime = took.length > 0 && p95(took) <= NOTIFY_LIMIT_MS && last <= NOTIFY_LIMIT_MS
    ok = inTime && ok
    const never = took.filter((t) => t === Infinity).length
    console.log(`  ${verdict(inTime)} chuông ${kind}: việc thứ k hiện sau câu trả lời ${quantiles(took)}, việc cuối ${last.toFixed(0)}ms, không bao giờ hiện ${never} (ngưỡng ≤ ${NOTIFY_LIMIT_MS}ms)`)
  }
  const perSecond = Math.max(0, ...frames.map((f, n) => frames.filter((g, m) => m >= n && g.at - f.at < 1000).length))
  const unread = must(await call(author, 'GET', '/api/notifications'), 200, 'chuông của chủ bài').items.filter((it) => !it.read)
  const two = unread.length === 2 && ['POST_COMMENT', 'POST_REACTION'].every((kind) => unread.some((it) => it.kind === kind && it.postId === post.id && it.peopleCount === PEOPLE))
  const signalIds = new Set(frames.map((f) => f.id)).size
  const bellOk = two && perSecond <= 2 && !closed && signalIds === 2
  ok = bellOk && ok
  console.log(`  ${verdict(bellOk)} chuông của chủ bài: ${unread.length} dòng chưa đọc ${JSON.stringify(unread.map((it) => [it.kind, it.peopleCount]))} (cần đúng 2, mỗi dòng ${PEOPLE} người), ${frames.length} tín hiệu, nhiều nhất ${perSecond} trong một giây (≤ 2), số id trong tín hiệu ${signalIds}${closed ? ', MẤT KẾT NỐI' : ''}`)

  const [rows, users, total] = community(`select count(*), count(distinct user_id), (select count(*) from post_comments where post_id = '${post.id}') from reactions where target_id = '${post.id}';`).split('|').map(Number)
  const lost = rowsOf('post_comments', 'id', commentIds, true)
  const exact = rows === PEOPLE && users === PEOPLE && total === PEOPLE && lost === 0
  console.log(`  ${verdict(exact)} database: ${rows} dòng cảm xúc của ${users} người, ${total} bình luận (cần ${PEOPLE}); bình luận đã trả 201 mà mất ${lost}`)
  ok = rowsMatch() && exact && ok

  // Bài lớn: chèn thẳng, rồi chủ bài xoá trong khi bảng tin và chat vẫn chạy.
  const big = await createPost(author, { text: 'bai lon', visibility: 'PUBLIC' })
  community(`begin;
    insert into reactions (target_id, user_id, post_id, kind, created_at)
      select '${big.id}', gen_random_uuid(), '${big.id}', (array[${KINDS.map((k) => `'${k}'`).join(',')}])[1 + n % ${KINDS.length}], now() from generate_series(1, ${BIG}) n;
    insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)
      select gen_random_uuid(), '${big.id}', (${uuids(LOUD.slice(0, 100))})[1 + n % 100], gen_random_uuid(), 'binh luan ' || n, now() from generate_series(1, ${BIG}) n;
    update posts set comment_count = ${BIG}, ${COUNTERS.map((column, k) => `${column} = (select count(*) from generate_series(1, ${BIG}) n where n % ${KINDS.length} = ${k})`).join(', ')}
      where id = '${big.id}';
    commit;
    analyze reactions; analyze post_comments;`)
  const during = TRIAL ? 4 : 10
  feedRow = tally()
  chatRow = tally()
  let deleted
  const second = await watched(async () => {
    lag = Math.max(lag, await paced([...background(during), { at: (during * 1000) / 2, run: async () => (deleted = await call(author, 'DELETE', `/api/posts/${big.id}`)) }]))
    return {}
  }, OWN_LAG_MS)
  clearInterval(memory)
  const left = Number(community(`select (select count(*) from posts where id = '${big.id}') + (select count(*) from reactions where post_id = '${big.id}') + (select count(*) from post_comments where post_id = '${big.id}');`))
  const quick = deleted.status === 204 && deleted.ms <= DELETE_LIMIT_MS && left === 0
  console.log(`  ${verdict(quick)} xoá bài ${BIG} cảm xúc và ${BIG} bình luận: ${deleted.status} sau ${deleted.ms.toFixed(0)}ms (ngưỡng ≤ ${DELETE_LIMIT_MS}ms), còn ${left} dòng`)
  ok = report('GET bảng tin trong lúc xoá', feedRow.times, feedRow.bad) && quick && ok
  ok = report('POST tin chat trong lúc xoá', chatRow.times, chatRow.bad) && ok
  stopping = true
  socket.close()
  console.log(`  ${machine(lowest)}`)
  const kept = paceKept(lag)
  return { ok, valid: kept && load.reliable && second.reliable }
}

// ---- media (TC-036, NFR-007) ----

// Hỏi tới khi hết PROCESSING, quá hạn thì chờ thêm 30 giây: cần biết là chậm bao nhiêu.
async function ready(read, from, limit) {
  for (;;) {
    const found = await read()
    const seconds = (performance.now() - from) / 1000
    if ((found && found.status !== 'PROCESSING') || seconds > limit + 30) return { status: found?.status ?? 'không đọc được', error: found?.error, seconds, found }
    await sleep(250)
  }
}
const fileOf = async (i, path) => (await call(i, 'GET', path)).data?.attachments?.[0]

async function media() {
  const SECONDS = TRIAL ? 5 : 180
  const QUEUED = TRIAL ? 2 : 5
  const long = clip(SECONDS)
  const picture = still('picture-12mp.jpg', '4000x3000')
  await signIn(2, 'post-media')
  friends([[ids[0], ids[1]]])
  const chat = `/api/conversations/${await openDirect(0, 1)}`
  console.log(`clip ${SECONDS} giây ${(long.length / 1e6).toFixed(1)} MB, ảnh 4000×3000 ${(picture.length / 1e6).toFixed(1)} MB; ${machine()}`)

  const slots = []
  for (let n = 0; n < QUEUED; n++) slots.push(await upload(0, '/api/posts', 'VIDEO', 'video/mp4', long))
  const videos = []
  for (const slot of slots) videos.push((await createPost(0, { attachmentIds: [slot] })).id)

  const inPost = async () => {
    const attachmentId = await upload(0, '/api/posts', 'IMAGE', 'image/jpeg', picture)
    const { id, sentAt } = await createPost(0, { attachmentIds: [attachmentId] })
    return ready(() => fileOf(1, `/api/posts/${id}`), sentAt, PICTURE_LIMIT_S)
  }
  const inChat = async () => {
    const attachmentId = await upload(0, chat, 'IMAGE', 'image/jpeg', picture)
    const { seq } = must(await call(0, 'POST', `${chat}/messages`, { clientMessageId: randomUUID(), text: '', attachmentIds: [attachmentId] }), 201, 'gửi tin ảnh')
    return ready(() => fileOf(1, `${chat}/messages/${seq}`), performance.now(), PICTURE_LIMIT_S)
  }
  const avatar = async () => {
    const ticket = must(await call(0, 'POST', '/api/users/me/avatar/tickets', { contentType: 'image/jpeg', contentLength: picture.length }), 201, 'xin link ảnh đại diện')
    await put(ticket.uploadUrl, picture, 'image/jpeg')
    must(await call(0, 'POST', `/api/users/me/avatar/tickets/${ticket.ticketId}/confirm`), 202, 'xác nhận ảnh đại diện')
    return ready(async () => (await call(0, 'GET', '/api/users/me')).data?.avatar, performance.now(), PICTURE_LIMIT_S)
  }
  let pictures
  const result = await watched(async () => {
    pictures = await Promise.all([inPost(), inChat(), avatar()])
    return {}
  }, OWN_LAG_MS)
  let ok = true
  const labels = ['ảnh của bài', 'ảnh chat', 'ảnh đại diện']
  pictures.forEach(({ status, error, seconds, found }, n) => {
    // Ảnh của bài còn phải có đủ ba cỡ, trong đó cỡ 1080.
    const sizes = n > 0 || Boolean(found?.small && found.medium && found.large)
    const good = status === 'READY' && seconds <= PICTURE_LIMIT_S && sizes
    ok = good && ok
    console.log(`  ${verdict(good)} ${labels[n]} 12 megapixel khi ${QUEUED} video đang chờ: ${status}${error ? ` ${error}` : ''} sau ${seconds.toFixed(1)} giây (ngưỡng ≤ ${PICTURE_LIMIT_S})${sizes ? '' : ', THIẾU CỠ ẢNH'}`)
  })
  const states = []
  for (const id of videos) states.push((await fileOf(0, `/api/posts/${id}`))?.status ?? 'không đọc được')
  const count = (status) => states.filter((it) => it === status).length
  const clean = count('READY') + count('PROCESSING') === QUEUED
  console.log(`  ${verdict(clean)} ${QUEUED} video sau khi ba ảnh xong: READY ${count('READY')}, PROCESSING ${count('PROCESSING')}, khác ${QUEUED - count('READY') - count('PROCESSING')}`)
  // Hàng đã trống thì ảnh không chứng minh được là không phải chờ; đã không đạt thì vẫn là không đạt.
  const waited = !ok || !clean || count('PROCESSING') > 0
  if (!waited) console.log('  không còn video nào chờ khi ba ảnh xong')
  return { ok: ok && clean, valid: waited && result.reliable }
}

// ---- relations (TC-039) và outage (TC-038) ----

const run = (command) =>
  new Promise((done, fail) => {
    console.log(`  $ ${command}`)
    spawn('bash', ['-c', command], { stdio: 'inherit' }).on('exit', (code) => (code === 0 ? done() : fail(new Error(`lệnh thoát ${code}: ${command}`))))
  })

// Cấp role cho người i rồi đăng nhập lại để token mang role.
async function grant(i, prefix, role) {
  const email = `${prefix}${i}@example.test`
  const [user] = await lib.kc('GET', `/users?email=${encodeURIComponent(email)}&exact=true`)
  await lib.kc('POST', `/users/${user.id}/role-mappings/realm`, [await lib.kc('GET', `/roles/${role}`)])
  const r = await lib.tokenCall('voyager', { grant_type: 'password', client_id: 'loadtest', username: email, password: lib.PASSWORD, scope: 'openid' })
  tokens[i] = (await r.json()).access_token
  must(await call(i, 'GET', '/api/users/me'), 200, `hồ sơ ${role}`)
}

const statusOf = async (i, id) => (await call(i, 'GET', `/api/posts/${id}`)).status
// Bài có trong nửa người quen của trang đầu hay không; null khi không đọc được bảng tin.
async function inCircle(i, id) {
  const { status, data } = await call(i, 'GET', '/api/feed')
  if (status !== 200) return null
  return data.items.some((it) => !it.followable && it.post.id === id)
}

async function relations() {
  const TIMES = TRIAL ? 3 : 20
  const ONCE = ['chặn khi RabbitMQ ngừng', 'khoá tài khoản', 'bỏ theo dõi', 'bỏ chặn', 'kết bạn', 'theo dõi']
  const pairs = TIMES * 2 + ONCE.length
  const prefix = `post-rel-${STAMP}-`
  const admin = pairs * 2
  await signIn(admin + 1, prefix)
  await grant(admin, prefix, 'ADMIN')
  // Cặp p: A = 2p đăng bài, B = 2p + 1 đọc.
  const pair = (p) => [2 * p, 2 * p + 1]
  const once = (name) => pair(TIMES * 2 + ONCE.indexOf(name))
  friends([...Array.from({ length: TIMES * 2 }, (_, p) => pair(p)), once('chặn khi RabbitMQ ngừng')].map(([a, b]) => [ids[a], ids[b]]))
  follows([once('bỏ theo dõi')].map(([a, b]) => [ids[b], ids[a]]))
  const [blocker, blocked] = once('bỏ chặn')
  sql(`insert into user_blocks (blocker_id, blocked_id, created_at) values ('${ids[blocker]}', '${ids[blocked]}', now());`)
  const post = async (a, visibility) => (await createPost(a, { text: `${MARK.post} quan hệ`, visibility })).id

  // before phải đúng trước khi làm việc (đồng thời để service nhớ Circle); trả số mili giây từ lúc gửi yêu cầu tới lúc after đúng.
  async function change(name, before, action, after, limit) {
    if (!(await before())) throw new Error(`${name}: trạng thái trước khi làm đã sai`)
    const from = performance.now()
    await action()
    for (;;) {
      const asked = performance.now()
      if (await after()) return asked - from
      if (asked - from > limit + 10_000) return Infinity
      await sleep(Math.max(0, asked + 200 - performance.now()))
    }
  }
  const act = (i, method, path, body, expected = 204) => async () => must(await call(i, method, path, body), expected, `${method} ${path}`)
  const sees = (b, id, code) => async () => (await statusOf(b, id)) === code
  const block = async (name, [a, b], action, limit = NOTIFY_LIMIT_MS) => {
    const id = await post(a, 'FRIENDS')
    return change(name, sees(b, id, 200), action(a, b), sees(b, id, 404), limit)
  }

  let ok = true
  const result = await watched(async () => {
    for (const [name, offset, action] of [
      ['chặn', 0, (a, b) => act(a, 'PUT', `/api/users/me/blocks/${ids[b]}`)],
      ['huỷ kết bạn', TIMES, (a, b) => act(a, 'DELETE', `/api/users/me/friends/${ids[b]}`)],
    ]) {
      const times = []
      for (let n = 0; n < TIMES; n++) times.push(await block(name, pair(offset + n), action))
      const good = p95(times) <= NOTIFY_LIMIT_MS
      ok = good && ok
      console.log(`  ${verdict(good)} ${name} ${TIMES} lần, tới lúc B nhận 404: ${quantiles(times)} (ngưỡng p95 ≤ ${NOTIFY_LIMIT_MS}ms)`)
    }

    const single = (name, ms) => {
      const good = ms <= SLOW_LIMIT_MS
      ok = good && ok
      console.log(`  ${verdict(good)} ${name}: ${(ms / 1000).toFixed(1)} giây (ngưỡng ≤ ${SLOW_LIMIT_MS / 1000})`)
    }
    await Promise.all(Object.entries({
      'khoá tài khoản': async ([a, b]) => {
        const id = await post(a, 'PUBLIC')
        return change('khoá tài khoản', sees(b, id, 200), act(admin, 'PUT', `/api/admin/users/${ids[a]}/status`, { locked: true }, 200), sees(b, id, 404), SLOW_LIMIT_MS)
      },
      'bỏ theo dõi': async ([a, b]) => {
        const id = await post(a, 'PUBLIC')
        return change('bỏ theo dõi', async () => (await inCircle(b, id)) === true, act(b, 'DELETE', `/api/users/me/following/${ids[a]}`), async () => (await inCircle(b, id)) === false, SLOW_LIMIT_MS)
      },
      'bỏ chặn': async ([a, b]) => {
        const id = await post(a, 'PUBLIC')
        return change('bỏ chặn', sees(b, id, 404), act(a, 'DELETE', `/api/users/me/blocks/${ids[b]}`), sees(b, id, 200), SLOW_LIMIT_MS)
      },
      'kết bạn': async ([a, b]) => {
        const id = await post(a, 'FRIENDS')
        return change('kết bạn', sees(b, id, 404), async () => {
          await act(b, 'POST', '/api/users/me/friend-requests', { userId: ids[a] }, 200)()
          await act(a, 'POST', `/api/users/me/friend-requests/${ids[b]}/accept`, undefined, 200)()
        }, sees(b, id, 200), SLOW_LIMIT_MS)
      },
      'theo dõi': async ([a, b]) => {
        const id = await post(a, 'PUBLIC')
        return change('theo dõi', async () => (await inCircle(b, id)) === false, act(b, 'PUT', `/api/users/me/following/${ids[a]}`, undefined, 200), async () => (await inCircle(b, id)) === true, SLOW_LIMIT_MS)
      },
    }).map(async ([name, work]) => single(name, await work(once(name)))))

    await run(env.DOWN_RABBITMQ)
    try {
      single('chặn khi RabbitMQ ngừng', await block('chặn khi RabbitMQ ngừng', once('chặn khi RabbitMQ ngừng'), (a, b) => act(a, 'PUT', `/api/users/me/blocks/${ids[b]}`), SLOW_LIMIT_MS))
    } finally {
      await run(env.UP_RABBITMQ)
    }
    return {}
  }, OWN_LAG_MS)
  console.log(`  ${machine()}`)
  return { ok, valid: result.reliable }
}

async function outage() {
  const WAIT_USER = TRIAL ? 2 : 65
  const SETTLE = TRIAL ? 1 : 5
  const FINAL = TRIAL ? 5 : 60
  const prefix = `post-out-${STAMP}-`
  // A đăng, B bạn của A, C người lạ, D bạn thứ ba cho nhóm chat, M kiểm duyệt viên.
  const [A, B, C, D, M] = [0, 1, 2, 3, 4]
  const picture = still('picture-nho.jpg', '640x480')
  await signIn(5, prefix)
  friends([[ids[A], ids[B]], [ids[A], ids[D]]])
  await grant(M, prefix, 'MODERATOR')
  const group = must(await call(A, 'POST', '/api/conversations/groups', { clientRequestId: randomUUID(), name: 'nhom chiu loi', memberIds: [ids[B], ids[D]] }), 201, 'tạo nhóm').id

  let ok = true
  let fivehundred = 0
  let leaks = 0
  const fail = (text) => {
    ok = false
    console.log(`  KHÔNG ĐẠT ${text}`)
  }
  async function expect(label, i, method, path, body, allowed) {
    const answer = await call(i, method, path, body)
    if (answer.status === 500) fivehundred++
    if (!allowed.includes(answer.status)) fail(`${label}: ${answer.status} ${answer.data?.code ?? ''}, cần ${allowed.join(' hoặc ')}`)
    return answer
  }
  // Người lạ không được đọc bài chỉ bạn bè, dù phụ thuộc nào đang ngừng.
  async function stranger(secret) {
    const one = await call(C, 'GET', `/api/posts/${secret}`)
    const feed = await call(C, 'GET', '/api/feed')
    fivehundred += [one, feed].filter((it) => it.status === 500).length
    if (one.status === 200 || feed.data?.items?.some((it) => it.post.id === secret)) leaks++
  }

  // Bài A đã gửi (bị 503 thì gửi lại cùng mã), bình luận và cảm xúc B đã làm xong: để đối chiếu sau cùng.
  const creates = []
  const commentIds = []
  const bell = []
  const pictures = []
  const newPost = (label, allowed, fields = {}) => {
    const body = { clientPostId: randomUUID(), text: `${MARK.post} ${label}`, visibility: 'FRIENDS', ...fields }
    creates.push(body.clientPostId)
    return expect(`${label}: A đăng bài`, A, 'POST', '/api/posts', body, allowed)
  }
  const interact = async (label, id) => {
    const reacted = await expect(`${label}: B bày tỏ cảm xúc`, B, 'PUT', `/api/posts/${id}/reaction`, { kind: 'LOVE' }, [200])
    const commented = await expect(`${label}: B bình luận`, B, 'POST', `/api/posts/${id}/comments`, { clientCommentId: randomUUID(), text: `${MARK.comment} ${label}` }, [201])
    if (commented.status === 201) commentIds.push(commented.data.id)
    if (reacted.status === 200 && commented.status === 201) bell.push({ label, id })
  }
  const withPicture = async (label) => {
    const attachmentId = await upload(A, '/api/posts', 'IMAGE', 'image/jpeg', picture)
    const answer = await newPost(`${label} kèm ảnh`, [201], { attachmentIds: [attachmentId] })
    if (answer.status === 201) pictures.push({ label, id: answer.data.id })
    return answer
  }
  const processing = (label, answer) => {
    if (answer.data?.attachments?.[0]?.status !== 'PROCESSING') fail(`${label}: ảnh phải hiện đang xử lý, thấy ${answer.data?.attachments?.[0]?.status}`)
  }
  const chat = (label, allowed) => expect(`${label}: B nhắn vào nhóm`, B, 'POST', `/api/conversations/${group}/messages`, { clientMessageId: randomUUID(), text: MARK.chat }, allowed)
  const link = (label) => expect(`${label}: xin link tải`, A, 'POST', '/api/posts/attachments', { files: [{ kind: 'IMAGE', contentType: 'image/jpeg', size: picture.length }] }, [201, 503])

  // Mỗi phụ thuộc: nhận bài P vừa đăng (B đã đọc nên Circle và tên đang được nhớ).
  const SCENARIOS = {
    USER_SERVICE: async (label, P) => {
      await expect(`${label}: còn nhớ, B đọc`, B, 'GET', `/api/posts/${P}`, undefined, [200])
      await interact(`${label} (còn nhớ)`, P)
      console.log(`  chờ ${WAIT_USER} giây cho phần nhớ hết hạn`)
      await sleep(WAIT_USER * 1000)
      await expect(`${label}: bảng tin`, B, 'GET', '/api/feed', undefined, [503])
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [503])
      await expect(`${label}: cảm xúc`, B, 'PUT', `/api/posts/${P}/reaction`, { kind: 'LIKE' }, [503])
      await newPost(label, [503])
      await chat(label, [201])
    },
    REDIS: async (label, P) => {
      await expect(`${label}: bảng tin`, B, 'GET', '/api/feed', undefined, [200])
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [200])
      await interact(label, P)
      await newPost(label, [201])
      await expect(`${label}: gỡ nội dung`, M, 'DELETE', `/api/moderation/posts/${P}`, undefined, [503])
    },
    RABBITMQ: async (label, P) => {
      await newPost(label, [201])
      await interact(label, P)
      processing(label, await withPicture(label))
      await chat(label, [201])
    },
    NOTIFICATION_SERVICE: async (label, P) => {
      await newPost(label, [201])
      await interact(label, P)
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [200])
    },
    MEDIA_WORKER: async (label, P) => {
      processing(label, await withPicture(label))
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [200])
    },
    CDN: async (label, P) => {
      await newPost(label, [201])
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [200])
      await link(label)
    },
    RUSTFS: async (label, P) => {
      await newPost(label, [201])
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [200])
      await link(label)
    },
    POSTGRES_COMMUNITY: async (label, P) => {
      await expect(`${label}: bảng tin`, B, 'GET', '/api/feed', undefined, [503])
      await expect(`${label}: đọc bài`, B, 'GET', `/api/posts/${P}`, undefined, [503])
      await newPost(label, [503])
      // Tin nhắn ở messaging-service, không dùng database của bài viết.
      await chat(label, [201])
      await expect(`${label}: chuông vẫn chạy`, A, 'GET', '/api/notifications', undefined, [200])
      await expect(`${label}: hồ sơ vẫn chạy`, A, 'GET', '/api/users/me', undefined, [200])
    },
  }

  const stuck = async () => {
    const left = []
    for (const { label, id } of pictures) if ((await fileOf(A, `/api/posts/${id}`))?.status !== 'READY') left.push(label)
    return left
  }
  for (const [name, scenario] of Object.entries(SCENARIOS)) {
    console.log(`---- ${name}`)
    const answer = await newPost(`trước khi dừng ${name}`, [201])
    if (answer.status !== 201) continue
    const P = answer.data.id
    if (!(await settled(A, answer.data))) fail(`${name}: bài đăng trước khi dừng không hiện`)
    await expect(`${name}: trước khi dừng, B đọc`, B, 'GET', `/api/posts/${P}`, undefined, [200])
    await stranger(P)
    await run(env[`DOWN_${name}`])
    try {
      await sleep(SETTLE * 1000)
      await scenario(name, P)
      await stranger(P)
    } finally {
      await run(env[`UP_${name}`])
    }
    const from = performance.now()
    let back = false
    while (!back && performance.now() - from < 60_000) {
      back = (await statusOf(B, P)) === 200 && (await call(B, 'GET', `/api/conversations/${group}/messages`)).status === 200
        && (await call(A, 'GET', '/api/notifications')).status === 200
        // media-worker không trả lời API nào của bài: chạy lại là khi file chờ đã xong, rồi mới tắt thứ tiếp theo.
        && (name !== 'MEDIA_WORKER' || !(await stuck()).length)
      if (!back) await sleep(1000)
    }
    console.log(`  ${verdict(back)} chạy lại sau ${((performance.now() - from) / 1000).toFixed(1)} giây kể từ lúc lệnh bật xong`)
    ok = back && ok
    await stranger(P)
  }

  // Bài bị từ chối: người dùng gửi lại cùng mã, phải ra đúng một dòng.
  console.log(`---- sau khi bật lại hết, chờ tối đa ${FINAL} giây`)
  const stored = () => community(`select client_post_id || '|' || count(*) from posts where client_post_id = any(${uuids(creates)}) group by client_post_id;`).split('\n').filter(Boolean).map((line) => line.split('|'))
  const have = new Set(stored().map(([id]) => id))
  for (const clientPostId of creates.filter((id) => !have.has(id))) {
    await expect('gửi lại bài bị từ chối', A, 'POST', '/api/posts', { clientPostId, text: `${MARK.post} gửi lại`, visibility: 'FRIENDS' }, [200, 201])
  }

  // Chuông đủ và không lặp: mỗi bài B đã tương tác có đúng một dòng mỗi loại, đúng một người.
  const lines = async () => {
    const all = []
    for (let cursor = null, n = 0; n < 20; n++) {
      const { status, data } = await call(A, 'GET', `/api/notifications${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ''}`)
      if (status !== 200) break
      all.push(...data.items)
      if (!(cursor = data.nextCursor)) break
    }
    return all
  }
  const wrongLines = (all) => bell.flatMap(({ label, id }) => ['POST_REACTION', 'POST_COMMENT'].flatMap((kind) => {
    const found = all.filter((it) => it.postId === id && it.kind === kind)
    return found.length === 1 && found[0].peopleCount === 1 ? [] : [`${label}: ${kind} ${found.length} dòng, số người ${found.map((it) => it.peopleCount)}`]
  }))
  let missingLines
  let stuckFiles
  for (const end = Date.now() + FINAL * 1000; ; await sleep(1000)) {
    missingLines = wrongLines(await lines())
    stuckFiles = await stuck()
    if ((!missingLines.length && !stuckFiles.length) || Date.now() > end) break
  }
  // Thêm một nhịp để bản lặp tới muộn kịp hiện.
  await sleep(SETTLE * 1000)
  missingLines = wrongLines(await lines())

  const notOnce = creates.length - stored().filter(([, n]) => n === '1').length
  const lost = rowsOf('post_comments', 'id', commentIds, true)
  const clean = !missingLines.length && !stuckFiles.length && notOnce === 0 && lost === 0 && bell.length > 0
  console.log(`  ${verdict(clean)} sau cùng: chuông thiếu hoặc lặp ${missingLines.length} trong ${bell.length * 2} dòng ${JSON.stringify(missingLines)}; file kẹt ${JSON.stringify(stuckFiles)}; bài không đúng một dòng ${notOnce}/${creates.length}; bình luận mất ${lost}`)
  const safe = leaks === 0 && fivehundred === 0
  console.log(`  ${verdict(safe)} người lạ đọc được bài chỉ bạn bè: ${leaks} lần; câu trả lời 500: ${fivehundred}`)
  const counted = rowsMatch()
  return { ok: ok && clean && safe && counted, valid: true }
}

;(async () => {
  if (TRIAL) console.log('CHẠY THỬ với số nhỏ: không phải bằng chứng')
  console.log(`${MODE}: ${machine()}`)
  noteMarks()
  const { ok, valid } = await { feed, api, hot, media, relations, outage }[MODE]()
  if (!valid) {
    console.log(`KẾT QUẢ ${MODE}: KHÔNG HỢP LỆ (máy đo hoặc hàng video), không tính đạt hay không đạt`)
    process.exit(3)
  }
  console.log(`KẾT QUẢ ${MODE}: ${ok ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  process.exit(ok ? 0 : 1)
})().catch((e) => {
  console.error(`FAIL ${e.message}`)
  process.exit(1)
})
