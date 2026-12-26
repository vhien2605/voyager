// Đo tải M19 (TC-039, NFR-003). Node 22, không cần cài thêm gì.
//   api: 500 người nhắn riêng và nhóm (50 nhóm 20 người, 200 tin cũ), trả lời, thu hồi tin của mình; tải ảnh lên, gửi ảnh, xem
//        cột ảnh đã gửi, lấy ảnh qua CDN; tạo nhóm 3, đổi tên, thêm, xoá, rời; mỗi người thao tác cách 3 đến 7 giây trong
//        60 giây; đạt khi mọi lời gọi p95 ≤ 1 giây, lỗi < 1%, tin đã thu hồi không còn chữ và ảnh, không file nào kẹt
//        PROCESSING quá 30 giây, mỗi nhóm đúng một ADMIN (TC-039). 409 do hai người cùng sửa một nhóm được đếm, không là lỗi.
//   latency: 10 cặp bạn, mỗi người 2 kết nối WebSocket, 200 tin lần lượt; đo từ lúc POST trả lời tới lúc người nhận có nội dung;
//            đạt khi p95 ≤ 2 giây, không thiếu tín hiệu, người ngoài không nhận gì (TC-010, NFR-005 a).
//   steady: 1000 người (500 cặp bạn, 20 nhóm 50 người), mỗi người 1 kết nối WebSocket, 1 triệu tin cũ; 50 tin một giây (40 riêng,
//           10 nhóm), hai lượt, mỗi lượt 15 giây làm nóng rồi 60 giây đo. Người số chẵn mở cuộc riêng, số lẻ mở nhóm: cuộc đang
//           mở thì after, 300 ms sau PUT read; cuộc kia thì size=1. Đạt khi mọi lời gọi p95 ≤ 1 giây, lỗi < 1%, tin và Đã xem
//           tới nơi p95 ≤ 2 giây, không mất, không lặp, không lạc người, con trỏ đúng (TC-031, TC-039, NFR-003, NFR-005 b).
//           Mất: thành viên không có nội dung ở cuộc đang mở, hoặc ở cuộc kia không nhận trang nào có seq mới nhất tới tin đó.
//           GROUPS=no: chỉ tin riêng, 50 tin một giây giữa 500 cặp, không nhóm nào, vẫn 1 triệu tin cũ.
//   burst: chuẩn bị như steady; hai lượt, cách nhau 30 giây yên: 1000 người mỗi người 1 tin trong cùng 1 giây (800 riêng, 200
//          nhóm); 409 CONFLICT hoặc 503 thì gửi lại cùng clientMessageId sau 1, 2, 4... giây, tối đa 60 giây. Đạt khi database
//          thêm đúng 1000 tin mỗi lượt, seq liền nhau, ai cũng có mỗi tin mới của hai cuộc đúng một lần (TC-032, NFR-004).
//   video: một mình trên stack; clip 1080p 20 giây rồi 180 giây, từ lúc POST tin trả lời tới lúc người kia thấy READY tối đa
//          50 và 210 giây; rồi 5 clip 180 giây xếp hàng, trong lúc đó một ảnh chat và một ảnh đại diện 12 megapixel tối đa
//          10 giây mỗi ảnh; không chờ 5 clip xong. File FAILED nào cũng là lỗi (TC-033, NFR-006). Clip và ảnh tạo bằng
//          ffmpeg trong CLIPS (mặc định ~/.cache/voyager-load-clips), có rồi thì dùng lại. TRIAL: 5 giây, 2 clip xếp hàng.
//   search: chèn 1 triệu tin trong 5.000 cuộc của riêng mình (stack có sẵn dữ liệu cũng được, kết quả chỉ chặt hơn); 20 người, mỗi người ở 200 cuộc; từ phổ biến (một phần ba số tin), hiếm
//           (10 tin), không có, 2 ký tự; mỗi loại ít nhất 100 lượt với 1 người rồi 20 người cùng lúc; đạt khi p95 ≤ 1 giây,
//           đủ kết quả và không câu trả lời nào có cuộc người tìm không ở trong (TC-034, NFR-007). Chèn xong thì chờ
//           recommend-service đưa hết vào chỉ mục (vòng đối chiếu 10 phút một lần). Sau đó độ mới: 50 tin một giây vào các nhóm
//           chung, 100 tin trong số đó được hỏi tới khi tìm thấy, đạt khi 95% không quá 2 giây (NFR-005, TC-015).
// SCAN_VALUES=<file> ghi lại từ khoá, tên nhóm, tên file, nội dung tin đã dùng để scan-logs.cjs tìm trong log.
// Máy đo không giữ được nhịp hoặc trễ quá 100 ms thì KHÔNG HỢP LỆ, mã thoát 3 (0 đạt, 1 không đạt, 2 gọi sai).
// Tuỳ chọn: TRIAL=yes chạy số nhỏ để thử script (không phải bằng chứng); API_LIMIT_MS chỉ cho phép siết ngưỡng 1000 ms,
// NOTIFY_LIMIT_MS chỉ cho phép siết ngưỡng 2000 ms. TRIAL_KC_URL, TRIAL_API_URL (chỉ cùng TRIAL=yes): máy chủ giả.
// Script tạo tài khoản, quan hệ bạn bè và tin giả thẳng vào database:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   MESSAGING_DB_CONTAINER=<container mongodb của messaging-service> \
//   [RECOMMEND_ES_CONTAINER=<container elasticsearch, chỉ search cần>] node infra/load-chat.cjs <api|latency|steady|burst|video|search>
// steady, burst: mỗi lệnh chỉ chạy một lần trên một stack. Một stack chạy được lần lượt steady, burst, api, search, video.
const { randomUUID } = require('node:crypto')
const { execFileSync } = require('node:child_process')
const { appendFileSync, existsSync, mkdirSync, readFileSync, renameSync } = require('node:fs')
const { cpus, homedir, totalmem } = require('node:os')
const { monitorEventLoopDelay } = require('node:perf_hooks')
const { join } = require('node:path')
const { Worker, isMainThread, parentPort, workerData } = require('node:worker_threads')
const { sleep, sql, pool, tokens, call, accounts, measure, watched, openSocket, quantiles, p95 } = require('./load-lib.cjs')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, MESSAGING_DB_CONTAINER, RECOMMEND_ES_CONTAINER, LOADTEST_DISPOSABLE } = process.env
const MODE = process.argv[2]
const TRIAL = process.env.TRIAL === 'yes'
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !MESSAGING_DB_CONTAINER || (MODE === 'search' && !RECOMMEND_ES_CONTAINER) || !['api', 'latency', 'steady', 'burst', 'video', 'search'].includes(MODE)) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, MESSAGING_DB_CONTAINER (search thêm RECOMMEND_ES_CONTAINER) và chọn lệnh: api, latency, steady, burst, video, search.')
  process.exit(2)
}
// latency: người i và i + PAIRS là một cặp. 200 tin chia 10 người gửi, dưới hạn 60 tin một phút (FR-005).
const PAIRS = TRIAL ? 3 : 10
const SAMPLES = TRIAL ? 12 : 200
// api: vòng bạn bè cần hơn 10 người.
const CROWD = MODE === 'steady' || MODE === 'burst'
const USERS = CROWD ? (TRIAL ? 20 : 1000) : MODE === 'latency' ? PAIRS * 2 : MODE === 'video' ? 2 : MODE === 'search' ? (TRIAL ? 4 : 20) : TRIAL ? 20 : 500
const SECONDS = TRIAL ? 45 : 60
const OLD_MESSAGES = 200
// Nhóm có sẵn. steady, burst: người i ở nhóm floor(i / GROUP).
const GROUP = MODE === 'api' ? (TRIAL ? 10 : 20) : TRIAL ? 5 : 50
// steady với GROUPS=no: chỉ tin riêng.
const NO_GROUPS = MODE === 'steady' && process.env.GROUPS === 'no'
const GROUPS = NO_GROUPS ? 0 : CROWD ? USERS / GROUP : TRIAL ? 4 : 50
const LIMIT_MS = Math.min(Number(process.env.API_LIMIT_MS ?? 1000), 1000)
const NOTIFY_LIMIT_MS = Math.min(Number(process.env.NOTIFY_LIMIT_MS ?? 2000), 2000)
// Chạy thân hàm body trong mongosh của messaging-service, trả giá trị nó return (qua JSON). Script đi qua stdin nên dài
// bao nhiêu cũng được.
const mongo = (body) => JSON.parse(execFileSync('docker', ['exec', '-i', MESSAGING_DB_CONTAINER, 'sh', '-c',
  'cat > /tmp/load.js && mongosh --quiet voyager_messaging /tmp/load.js'], {
  input: `const U = (s) => UUID(s), L = (n) => Long.fromNumber(n), str = (u) => u.toUUID().toString()
    const insert = (name, docs) => docs.length && db.getCollection(name).insertMany(docs, { ordered: false })
    print(JSON.stringify((() => { ${body} })() ?? null))`,
  encoding: 'utf8',
  maxBuffer: 512 * 2 ** 20,
}).trim().split('\n').at(-1))
const list = (values) => `${JSON.stringify(values)}.map(U)`
const any = (list) => list[Math.floor(Math.random() * list.length)]
const upTo = (n) => 1 + Math.floor(Math.random() * n)

// Mọi chữ, tên, từ khoá mà các lệnh dùng: log của service và CDN không được có (TC-035).
const SEARCH_WORDS = { 'phổ biến': 'vịnhxanh', 'hiếm': 'đèolũng', 'không có': 'quỳnhzzkhông', '2 ký tự': 'ỹz' }
const note = (kind, value) => process.env.SCAN_VALUES && appendFileSync(process.env.SCAN_VALUES, `${kind}\t${value}\n`, { mode: 0o600 })
function noteValues() {
  for (const text of ['tin cu so ', 'tin do tai', 'tin do tre ', 'tin tim so ', 'tin tim moi ']) note('nội dung tin', text)
  for (const word of Object.values(SEARCH_WORDS)) {
    note('từ khoá', word)
    note('từ khoá', word.normalize('NFD').replace(/\p{M}/gu, '').replaceAll('đ', 'd'))
  }
  for (const name of ['nhom tam', 'nhom doi ten', 'Nhóm tìm ', ...Array.from({ length: 20 }, (_, n) => `nhom ${n}`)]) note('tên nhóm', name)
  for (const file of ['clip-5s.mp4', 'clip-20s.mp4', 'clip-180s.mp4', 'picture-12mp.jpg']) note('tên file', file)
}

const ids = []
// Cuộc trò chuyện của từng người: { id, other, last, group }; mỗi thành viên một bản riêng, last là số cuối chính họ biết.
const mine = Array.from({ length: USERS }, () => [])
// Trang sau của danh sách mà từng người đang cầm.
const cursors = []
// Mọi câu trả lời 201, để đối chiếu với database.
const sent = []
// Đường dẫn các tin người i đã gửi và chưa thu hồi; số lần thu hồi thành công; số lần trích dẫn sai tin.
const own = Array.from({ length: USERS }, () => [])
let recalls = 0
// Tin đã thu hồi từ trước lượt đo: stack có thể vừa chạy ca khác.
let recalledBefore = 0
let wrongQuotes = 0

// Một stack chạy lần lượt nhiều lệnh: burst, api, search, video dùng tài khoản riêng nên chỉ thấy cuộc trò chuyện của mình.
const ACCOUNTS = { api: 'api', burst: 'dot', search: 'tim', video: 'video' }[MODE] ?? 'chat'
async function signIn() {
  await accounts(USERS, ACCOUNTS, async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
    ids[i] = me.data.userId
  })
}
const uuids = () => ids.map((id) => `'${id}'::uuid`).join(',')
// Cuộc trò chuyện có người của lượt chạy này: mọi phép đếm chỉ nhìn vào đó, không tính dữ liệu của lệnh chạy trước.
const OURS = () => `const ours = db.conversations.distinct('_id', { 'members.userId': { $in: ${list(ids)} } })`

// Tin cũ: hai người gửi xen kẽ, con trỏ của mỗi người ít nhất tới tin cuối của chính họ.
const oldMessages = (per) => mongo(`
  const now = Date.now()
  let batch = []
  for (const c of db.conversations.find({ kind: 'DIRECT', lastSeq: 0 }, { directKey: 1 }).toArray()) {
    const users = c.directKey.split(':').map(U)
    for (let n = 1; n <= ${per}; n++) {
      const at = new Date(now - (${per + 1} - n) * 60000)
      batch.push({ conversationId: c._id, seq: L(n), senderId: users[n % 2], clientMessageId: UUID(), kind: 'TEXT',
        content: { text: 'tin cu so ' + n }, sentAt: at, changedAt: at })
      if (batch.length === 10000) { insert('messages', batch); batch = [] }
    }
    users.forEach((userId, k) => db.read_states.updateOne({ conversationId: c._id, userId },
      { $set: { deliveredSeq: L(${per}), readSeq: L(k ? ${per - 1} : ${per}) }, $setOnInsert: { muted: false } }, { upsert: true }))
    db.conversations.updateOne({ _id: c._id }, { $set: { lastSeq: L(${per}), lastMessageAt: new Date(now - 60000) } })
  }
  insert('messages', batch)`)
// Nhóm vào thẳng database: thành viên đầu là ADMIN, người gửi tin cũ xoay vòng, ai cũng còn đúng tin cuối chưa xem
// (người gửi nó thì đã xem). Không cần dòng SYSTEM.
function insertGroups(groups, per) {
  if (!groups.length) return
  const rows = groups.map(({ id, members }) => ({ id, users: members.map((u) => ids[u]) }))
  mongo(`
    const now = Date.now()
    ;${JSON.stringify(rows)}.forEach((g, n) => {
      const id = U(g.id)
      const users = g.users.map(U)
      db.conversations.insertOne({ _id: id, kind: 'GROUP', name: 'nhom ' + n, version: L(0), rev: L(0), lastSeq: L(${per}),
        lastMessageAt: new Date(now - 60000), createdAt: new Date(now), createdBy: users[0], clientRequestId: UUID(),
        members: users.map((userId, k) => ({ userId, role: k ? 'MEMBER' : 'ADMIN', joinedSeq: L(0), joinedPosition: k, joinedAt: new Date(now) })) })
      insert('read_states', users.map((userId, k) => ({ conversationId: id, userId, deliveredSeq: L(${per}),
        readSeq: L(k === ${per} % users.length ? ${per} : ${per - 1}), muted: false })))
      let batch = []
      for (let s = 1; s <= ${per}; s++) {
        const at = new Date(now - (${per + 1} - s) * 60000)
        batch.push({ conversationId: id, seq: L(s), senderId: users[s % users.length], clientMessageId: UUID(), kind: 'TEXT',
          content: { text: 'tin cu so ' + s }, sentAt: at, changedAt: at })
        if (batch.length === 10000 || s === ${per}) { insert('messages', batch); batch = [] }
      }
    })`)
}
// Người i và i + half là một cặp bạn.
const befriendPairs = (half) =>
  sql(`with p as (select a, row_number() over () - 1 as i from unnest(array[${uuids()}]) a)
       insert into friendships (user_low, user_high, status, requested_by, request_id, created_at, accepted_at)
       select least(p.a, q.a), greatest(p.a, q.a), 'ACCEPTED', p.a, gen_random_uuid(), now(), now()
       from p join p q on q.i = p.i + ${half}
       on conflict do nothing;`)

async function prepare() {
  await signIn()
  // Vòng tròn: ai cũng là bạn của năm người kế tiếp.
  sql(`with p as (select a, row_number() over () - 1 as i from unnest(array[${uuids()}]) a)
       insert into friendships (user_low, user_high, status, requested_by, request_id, created_at, accepted_at)
       select least(p.a, q.a), greatest(p.a, q.a), 'ACCEPTED', p.a, gen_random_uuid(), now(), now()
       from p cross join generate_series(1, 5) k join p q on q.i = (p.i + k) % ${USERS}
       on conflict do nothing;
       analyze friendships;`)
  await pool(USERS * 2, 10, async (n) => {
    const from = Math.floor(n / 2)
    const to = (from + 1 + (n % 2)) % USERS
    const { status, data } = await call(from, 'POST', '/api/conversations/direct', { userId: ids[to] })
    if (status !== 200) throw new Error(`mở cuộc trò chuyện lỗi ${status}`)
    const conversation = { id: data.id, last: OLD_MESSAGES }
    mine[from].push({ ...conversation, other: ids[to] })
    mine[to].push({ ...conversation, other: ids[from] })
  })
  oldMessages(OLD_MESSAGES)
  // Nửa sau các nhóm lệch nửa nhóm để không trùng thành viên với nửa đầu; mỗi người ở hai nhóm.
  const groups = Array.from({ length: GROUPS }, (_, g) => ({
    id: randomUUID(),
    members: Array.from({ length: GROUP }, (_, k) => (g * GROUP + k + (g >= GROUPS / 2 ? GROUP >> 1 : 0)) % USERS),
  }))
  insertGroups(groups, OLD_MESSAGES)
  groups.forEach(({ id, members }) => members.forEach((u) => mine[u].push({ id, last: OLD_MESSAGES, group: true })))
  const [conversations, messages] = mongo(`${OURS()}
    return [ours.length, db.messages.countDocuments({ conversationId: { $in: ours } })]`)
  console.log(`chuẩn bị: ${USERS} người đăng nhập, ${conversations} cuộc trò chuyện, ${messages} tin cũ`)
}

// JPEG 32×32 (tạo một lần), thêm đoạn chú thích sau APP0 cho đủ khoảng 60 KB: vẫn là JPEG hợp lệ.
const TINY_JPEG = Buffer.from('/9j/4AAQSkZJRgABAgAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAAgACADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwDjqKKK/RD589Yooor+bT9RPJ6KKK/pI/Lj1iiiiv5tP1E//9k=', 'base64')
const JPEG = (() => {
  const at = 4 + TINY_JPEG.readUInt16BE(4)
  const comment = Buffer.alloc(60_000 - TINY_JPEG.length, 0x20)
  comment.writeUInt16BE(0xfffe, 0)
  comment.writeUInt16BE(comment.length - 2, 2)
  return Buffer.concat([TINY_JPEG.subarray(0, at), comment, TINY_JPEG.subarray(at)])
})()
// Phần thao tác dành cho ảnh và nhóm; phần còn lại là tin nhắn như trước.
const SHARE = TRIAL ? { picture: 0.12, gallery: 0.08, cdn: 0.12, group: 0.12 } : { picture: 0.04, gallery: 0.03, cdn: 0.03, group: 0.015 }
const NEW_ROWS = ['POST xin link tải', 'PUT tải ảnh lên kho', 'POST gửi ảnh', 'GET ảnh đã gửi', 'GET ảnh từ CDN',
  'GET cuộc trò chuyện nhóm', 'GET trang mới nhất nhóm', 'POST trả lời nhóm', 'POST gửi tin nhóm',
  'POST tạo nhóm', 'PATCH đổi tên nhóm', 'POST thêm người', 'DELETE xoá người', 'DELETE rời nhóm']
// 409 mà hợp đồng cho phép khi hai người cùng sửa một nhóm.
const GROUP_CONFLICTS = ['VERSION_CONFLICT', 'ALREADY_MEMBER', 'GROUP_FULL', 'CONFLICT']
const conflicts = {}
// Các bước còn dở của từng người, và việc làm với câu trả lời của thao tác đang chạy.
const queue = Array.from({ length: USERS }, () => [])
const after = []
// Link ảnh người i đã thấy, cuộc đã có ảnh, tin đã xin thu hồi (ảnh của nó được phép không còn).
const links = Array.from({ length: USERS }, () => [])
const withPictures = new Set()
const recalled = new Set()
const names = new Set()
let pictures = 0

// Gọi ra ngoài gateway: kho file và CDN, theo link đã ký.
async function direct(url, init, timeout = 15_000) {
  const start = performance.now()
  let status = 0
  try {
    const r = await fetch(url, { ...init, signal: AbortSignal.timeout(timeout) })
    await r.arrayBuffer()
    status = r.status
  } catch { /* status 0: mất kết nối hoặc quá 15 giây */ }
  return { ms: performance.now() - start, status }
}

function remember(i, conversation, seq, attachments = []) {
  for (const it of attachments) {
    if (!it.small) continue
    withPictures.add(conversation)
    links[i].push({ key: `${conversation}/${seq}`, url: it.small })
    if (links[i].length > 20) links[i].shift()
  }
}

// Một ảnh: xin link, PUT vào kho, gửi tin không chữ; ba thao tác liên tiếp của cùng người.
function picture(i) {
  const path = `/api/conversations/${any(mine[i]).id}`
  after[i] = (status, data) => {
    if (status !== 201) return
    const [slot] = data.items
    queue[i].push(
      () => {
        after[i] = (put) => {
          if (put !== 200) queue[i] = []
        }
        const send = () => direct(slot.uploadUrl, { method: 'PUT', headers: { 'Content-Type': 'image/jpeg' }, body: JPEG })
        return ['PUT tải ảnh lên kho', 'PUT', slot.uploadUrl, undefined, [200], send]
      },
      () => ['POST gửi ảnh', 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: '', attachmentIds: [slot.attachmentId] }, [201]],
    )
  }
  return ['POST xin link tải', 'POST', `${path}/attachments`, { files: [{ kind: 'IMAGE', contentType: 'image/jpeg', size: JPEG.length }] }, [201]]
}

const gallery = (i) => {
  const known = mine[i].filter((it) => withPictures.has(it.id))
  return ['GET ảnh đã gửi', 'GET', `/api/conversations/${any(known.length ? known : mine[i]).id}/attachments`, undefined, [200]]
}

function fromCdn(i) {
  // Chưa thấy ảnh nào thì mượn link người khác đã thấy (link ký không gắn với người), để CDN có đủ mẫu.
  const known = (links[i].length ? links[i] : links.flat()).filter((it) => !recalled.has(it.key))
  // Chưa ai có link thì xem cột ảnh để lấy.
  if (!known.length) return gallery(i)
  const { key, url } = any(known)
  const send = async () => {
    const answer = await direct(url)
    // Tin bị thu hồi trong lúc đang lấy: file đã xoá là đúng.
    return answer.status !== 200 && recalled.has(key) ? { ...answer, status: 200 } : answer
  }
  return ['GET ảnh từ CDN', 'GET', url, undefined, [200], send]
}

// Một nhóm tạm của người i: tạo với hai người kế, đổi tên, thêm người thứ ba, xoá một người, rồi rời (người vào trước lên thay).
function newGroup(i) {
  const friend = (k) => ids[(i + k) % USERS]
  let group
  const step = (name, method, path, body, expected) => {
    const send = async () => {
      const answer = await call(i, method, path(), body?.())
      if (answer.status !== 409 || !GROUP_CONFLICTS.includes(answer.data?.code)) return answer
      conflicts[answer.data.code] = (conflicts[answer.data.code] ?? 0) + 1
      return { ...answer, status: expected, conflict: true }
    }
    return [name, method, path(), undefined, [expected], send]
  }
  const next = (make) => () => {
    after[i] = (status) => {
      if (status !== make.expected) queue[i] = []
    }
    return step(...make.args, make.expected)
  }
  const at = () => `/api/conversations/${group.id}`
  after[i] = (status, data) => {
    if (status !== 201) return
    group = data
    queue[i].push(...[
      { expected: 200, args: ['PATCH đổi tên nhóm', 'PATCH', at, () => ({ name: 'nhom doi ten', version: group.version })] },
      { expected: 200, args: ['POST thêm người', 'POST', () => `${at()}/members`, () => ({ userIds: [friend(3)] })] },
      { expected: 204, args: ['DELETE xoá người', 'DELETE', () => `${at()}/members/${friend(1)}`, undefined] },
      { expected: 204, args: ['DELETE rời nhóm', 'DELETE', () => `${at()}/members/${ids[i]}`, undefined] },
    ].map(next))
  }
  return ['POST tạo nhóm', 'POST', '/api/conversations/groups', { clientRequestId: randomUUID(), name: 'nhom tam', memberIds: [friend(1), friend(2)] }, [201]]
}

// Mỗi thao tác trả [tên, method, path, body, các mã coi là đúng, hàm gọi riêng nếu không đi qua call].
function nextAction(i) {
  after[i] = undefined
  if (queue[i].length) return queue[i].shift()()
  // Vừa nhận một trang còn nữa thì lần thao tác kế cuộn xuống lấy trang sau.
  const cursor = cursors[i]
  if (cursor) {
    cursors[i] = undefined
    return ['GET danh sách trang sau', 'GET', `/api/conversations?size=2&cursor=${encodeURIComponent(cursor)}`, undefined, [200]]
  }
  let roll = Math.random()
  for (const [share, action] of [[SHARE.picture, picture], [SHARE.gallery, gallery], [SHARE.cdn, fromCdn], [SHARE.group, newGroup]]) {
    if (roll < share) return action(i)
    roll -= share
  }
  const conversation = any(mine[i])
  const path = `/api/conversations/${conversation.id}`
  const of = conversation.group ? ' nhóm' : ''
  const dice = Math.random()
  if (dice < 0.2) return [`POST gửi tin${of}`, 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai' }, [201]]
  if (dice < 0.27) return [`POST trả lời${of}`, 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai', replyToSeq: upTo(conversation.last) }, [201]]
  // Chưa có tin nào để thu hồi thì lần này lấy trang mới nhất.
  if (dice < 0.3 && own[i].length) {
    const target = own[i].splice(upTo(own[i].length) - 1, 1)[0]
    const [, , , id, , seq] = target.split('/')
    recalled.add(`${id}/${seq}`)
    return ['DELETE thu hồi', 'DELETE', target, undefined, [204]]
  }
  if (dice < 0.52) return [`GET trang mới nhất${of}`, 'GET', `${path}/messages`, undefined, [200]]
  if (dice < 0.59) return ['GET trang before', 'GET', `${path}/messages?before=${1 + upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.63) return ['GET trang around', 'GET', `${path}/messages?around=${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.67) return ['GET một tin', 'GET', `${path}/messages/${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.74) return [`GET cuộc trò chuyện${of}`, 'GET', path, undefined, [200]]
  if (dice < 0.78) return ['POST mở lại tin riêng', 'POST', '/api/conversations/direct', { userId: any(mine[i].filter((it) => !it.group)).other }, [200]]
  // Mỗi người có ít cuộc trò chuyện hơn cỡ trang 20: thỉnh thoảng xin trang 2 để có trang sau.
  if (dice < 0.88) return ['GET danh sách', 'GET', Math.random() < 0.7 ? '/api/conversations' : '/api/conversations?size=2', undefined, [200]]
  if (dice < 0.93) return ['GET số chưa đọc', 'GET', '/api/conversations/unread-count', undefined, [200]]
  if (dice < 0.99) return ['PUT đã xem', 'PUT', `${path}/read`, { seq: conversation.last }, [204]]
  return ['PUT tắt thông báo', 'PUT', `${path}/mute`, { muted: Math.random() < 0.5 }, [204]]
}

// Ghi nhớ số mới nhất người i đã thấy, để báo đã xem và để hỏi trang.
function saw(i, id, seq) {
  const conversation = mine[i].find((it) => it.id === id)
  if (conversation && seq > conversation.last) conversation.last = seq
}

function done(i, { name, method, path, body, status, data }) {
  names.add(name)
  after[i]?.(status, data)
  if (status === 200 && method === 'GET' && data) {
    const id = path.split(/[/?]/)[3]
    if (name.startsWith('GET danh sách')) {
      if (data.nextCursor) cursors[i] = data.nextCursor
      data.items.forEach((it) => saw(i, it.id, it.lastMessage.seq))
    } else if (name === 'GET ảnh đã gửi') data.items.forEach((it) => remember(i, id, it.seq, [it.attachment]))
    else if (data.lastSeq !== undefined) {
      saw(i, id, data.lastSeq)
      data.items?.forEach((it) => remember(i, id, it.seq, it.attachments))
    }
  }
  if (status === 204 && method === 'DELETE' && path.includes('/messages/')) recalls++
  if (status !== 201 || !path.endsWith('/messages')) return
  own[i].push(`${path}/${data.seq}`)
  if ((data.replyTo?.seq ?? null) !== (body.replyToSeq ?? null)) wrongQuotes++
  if (body.attachmentIds) pictures++
  const id = path.split('/')[3]
  sent.push([id, ids[i], body.clientMessageId, data.seq])
  saw(i, id, data.seq)
}

// Mỗi 201 có đúng một dòng mang đúng seq đã trả; mỗi cuộc trò chuyện có seq 1..n liền nhau và last_seq = n;
// số tin đã thu hồi bằng số lần thu hồi thành công. Tin TEXT đã thu hồi thì không còn chữ và file, chưa thu hồi thì còn chữ
// hoặc file; dòng SYSTEM chỉ có chữ khi là CREATED, RENAMED. Mỗi nhóm đúng một ADMIN, tối đa 50 người; ai đã bị xoá hoặc đã
// rời thì không có tin nào sau dòng báo đó, cho tới dòng thêm lại.
function stored() {
  const [wrong, conversations, messages, broken, pointers, allRecalled, uneven, system, groups, ghosts] = mongo(`${OURS()}
    const inOurs = { conversationId: { $in: ours } }
    const wrong = ${JSON.stringify(sent)}.filter(([c, s, k, n]) => {
      const found = db.messages.find({ conversationId: U(c), senderId: U(s), clientMessageId: U(k) }, { seq: 1 }).toArray()
      return found.length !== 1 || Number(found[0].seq) !== n
    }).length
    const stats = new Map(db.messages.aggregate([{ $match: inOurs },
      { $group: { _id: '$conversationId', n: { $sum: 1 }, low: { $min: '$seq' }, high: { $max: '$seq' } } }], { allowDiskUse: true })
      .toArray().map((it) => [str(it._id), it]))
    const rows = db.conversations.find({ _id: { $in: ours } }, { kind: 1, lastSeq: 1, members: 1 }).toArray()
    let messages = 0, broken = 0, groups = 0
    const last = new Map(), members = new Set()
    for (const c of rows) {
      const id = str(c._id)
      const m = stats.get(id) ?? { n: 0, low: 1, high: 0 }
      const seq = Number(c.lastSeq)
      messages += m.n
      if (seq !== m.n || seq !== Number(m.high) || Number(m.low) !== 1) broken++
      last.set(id, seq)
      c.members.forEach((it) => members.add(id + str(it.userId)))
      if (c.kind === 'GROUP' && (c.members.filter((it) => it.role === 'ADMIN').length !== 1 || c.members.length > 50)) groups++
    }
    let pointers = 0
    db.read_states.find(inOurs).forEach((it) => {
      const id = str(it.conversationId)
      if (members.has(id + str(it.userId)) && (Number(it.readSeq) > Number(it.deliveredSeq) || Number(it.deliveredSeq) > last.get(id))) pointers++
    })
    const files = new Set(db.attachments.find({ ...inOurs, seq: { $exists: true } }).toArray().map((it) => str(it.conversationId) + '/' + Number(it.seq)))
    const filed = (it) => files.has(str(it.conversationId) + '/' + Number(it.seq))
    const recalled = db.messages.find({ ...inOurs, recalledAt: { $exists: true } }).toArray()
    const empty = db.messages.find({ ...inOurs, kind: 'TEXT', recalledAt: { $exists: false }, 'content.text': { $in: [null, ''] } }).toArray()
    const uneven = recalled.filter((it) => it.kind === 'TEXT' && (it.content?.text || it.content?.sharedPostId || filed(it))).length
      + empty.filter((it) => !filed(it)).length
    const lines = db.messages.find({ ...inOurs, kind: 'SYSTEM' }).toArray()
    const system = lines.filter((it) => Boolean(it.content?.system?.name) !== ['CREATED', 'RENAMED'].includes(it.content?.system?.action)
      || it.recalledAt || filed(it)).length
    // Đi từ các dòng xoá và rời (ít), không đi từ một triệu tin.
    let ghosts = 0
    for (const g of lines.filter((it) => ['LEFT', 'REMOVED'].includes(it.content.system.action))) {
      const u = g.content.system.action === 'LEFT' ? g.senderId : g.content.system.subjects[0]
      const back = db.messages.find({ conversationId: g.conversationId, seq: { $gt: g.seq },
        'content.system.action': { $in: ['ADDED', 'CREATED'] }, 'content.system.subjects': u }).sort({ seq: 1 }).limit(1).toArray()[0]
      ghosts += db.messages.countDocuments({ conversationId: g.conversationId, senderId: u,
        seq: { $gt: g.seq, ...(back && { $lt: back.seq }) } })
    }
    return [wrong, rows.length, messages, broken, pointers, recalled.length, uneven, system, groups, ghosts]`)
  const recalledNow = allRecalled - recalledBefore
  const ok = sent.length > 0 && wrong === 0 && broken === 0 && pointers === 0 && wrongQuotes === 0 && (MODE !== 'api' || TRIAL || recalls > 0)
    && recalledNow === recalls && uneven === 0 && system === 0 && groups === 0 && ghosts === 0
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} database: ${sent.length} câu trả lời gửi tin, không đúng một dòng ${wrong}; ${conversations} cuộc trò chuyện, ${messages} tin, seq hở hoặc last_seq lệch ${broken}; thành viên có read_seq > delivered_seq hoặc delivered_seq > last_seq: ${pointers}`)
  console.log(`  trả lời kèm trích dẫn sai tin ${wrongQuotes}; ${recalls} lần thu hồi trả 204, ${recalledNow} tin bị thu hồi trong lượt đo theo database; tin TEXT sai luật chữ và file: ${uneven}; dòng SYSTEM sai: ${system}; nhóm không đúng một ADMIN hoặc quá 50 người: ${groups}; tin của người sau khi họ bị xoá hoặc rời: ${ghosts}`)
  return ok
}

// ---- latency (TC-010, NFR-005 a) ----

const sockets = []
// Một tab của người user: ghi mọi tín hiệu chat.*; chat.message đầu tiên của một tin thì gọi onMessage.
async function tab(user, onMessage) {
  const it = { user, signals: [], seen: new Set(), lost: false }
  const { status, data } = await call(user, 'POST', '/api/notifications/ws-tickets')
  if (status !== 201) throw new Error(`xin vé ${status}`)
  const { socket, opened } = openSocket(data.ticket, {
    message({ type, data }) {
      if (!type.startsWith('chat.')) return
      it.signals.push(data.conversationId)
      const key = `${data.conversationId}/${data.seq}`
      if (type !== 'chat.message' || it.seen.has(key)) return
      it.seen.add(key)
      onMessage?.(data.conversationId, data.seq)
    },
    close() { it.lost = !stopping },
  })
  sockets.push(socket)
  await opened
  return it
}
let stopping = false
function disconnectAll() {
  stopping = true
  sockets.forEach((it) => it.close())
}

async function latency() {
  befriendPairs(PAIRS)
  // Người nhận: tab nhận tín hiệu thì lấy tin như client thật (trang after, đồng thời là Đã nhận).
  const texts = new Map()
  let failedFetches = 0
  const pairs = []
  for (let n = 0; n < PAIRS; n++) {
    const from = n
    const to = n + PAIRS
    const { status, data } = await call(from, 'POST', '/api/conversations/direct', { userId: ids[to] })
    if (status !== 200) throw new Error(`mở cuộc trò chuyện lỗi ${status}`)
    const id = data.id
    const receivers = await Promise.all([0, 1].map(async (k) => {
      return tab(to, async (conversationId, seq) => {
        // after phải là số dương: tin đầu tiên thì lấy trang mới nhất.
        const page = await call(to, 'GET', `/api/conversations/${conversationId}/messages${seq > 1 ? `?after=${seq - 1}` : ''}`)
        const message = page.status === 200 && page.data.items.find((it) => it.seq === seq)
        if (message) texts.set(`${k}/${conversationId}/${message.text}`, performance.now())
        else failedFetches++
      })
    }))
    // Hai kết nối của người gửi: một đóng vai tab đang gửi, một là "kết nối kia".
    const own = await Promise.all([tab(from), tab(from)])
    pairs.push({ id, from, receivers, own })
  }
  await sleep(1000)

  const times = []
  let early = 0
  let noText = 0
  let noSignal = 0
  let ownMissing = 0
  const refused = {}
  for (let n = 0; n < SAMPLES; n++) {
    const { id, from, receivers, own } = pairs[n % PAIRS]
    const text = `tin do tre ${n}`
    const { status, data } = await call(from, 'POST', `/api/conversations/${id}/messages`, { clientMessageId: randomUUID(), text })
    const answered = performance.now()
    if (status !== 201) {
      refused[status] = (refused[status] ?? 0) + 1
      continue
    }
    const key = `${id}/${data.seq}`
    const all = () => receivers.every((_, k) => texts.has(`${k}/${id}/${text}`)) && own.every((it) => it.seen.has(key))
    for (const end = Date.now() + 10_000; Date.now() < end && !all(); ) await sleep(5)
    receivers.forEach((it, k) => {
      const at = texts.get(`${k}/${id}/${text}`)
      if (!it.seen.has(key)) noSignal++
      if (at === undefined) return noText++
      if (at < answered) early++
      times.push(at - answered)
    })
    ownMissing += own.filter((it) => !it.seen.has(key)).length
  }
  // Chờ thêm để tín hiệu đi lạc (nếu có) kịp tới.
  await sleep(2000)
  const everyone = pairs.flatMap((pair) => [...pair.receivers, ...pair.own].map((it) => ({ it, id: pair.id })))
  const strangers = everyone.reduce((sum, { it, id }) => sum + it.signals.filter((c) => c !== id).length, 0)
  const lost = everyone.filter(({ it }) => it.lost).length
  disconnectAll()
  const expected = SAMPLES * 2
  const ok = times.length === expected && noSignal === 0 && ownMissing === 0 && strangers === 0 && lost === 0 && p95(times) <= NOTIFY_LIMIT_MS
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${SAMPLES} tin qua ${PAIRS} cặp: người nhận có nội dung ${times.length}/${expected} (2 tab), thiếu nội dung ${noText}, thiếu tín hiệu ở người nhận ${noSignal}, ở người gửi ${ownMissing}, người ngoài nhận ${strangers}, kết nối bị mất ${lost}, lấy tin lỗi ${failedFetches}, gửi bị từ chối ${JSON.stringify(refused)}`)
  console.log(`  từ lúc POST trả lời tới lúc người nhận có nội dung: ${quantiles(times)} (ngưỡng p95 ≤ ${NOTIFY_LIMIT_MS}ms); số mẫu tới trước câu trả lời POST: ${early}`)
  return ok
}

// ---- steady (TC-031, NFR-003, NFR-005 b) và burst (TC-032, NFR-004) ----

const RATE = TRIAL ? 5 : 50
const WARMUP = TRIAL ? 3 : 15
const STEADY = TRIAL ? 10 : 60
// Không nhóm thì các cặp nhận cả phần tin cũ của nhóm, để tổng vẫn 1 triệu.
const OLD_PER_PAIR = TRIAL ? 200 : NO_GROUPS ? 2000 : 1600
const OLD_PER_GROUP = TRIAL ? 500 : 10_000
// Máy đo chậm quá mức này (vòng lặp, hoặc gửi trễ nhịp) thì số đo không dùng được.
const OWN_LAG_MS = 100
// Báo đã xem sau khi có tin, như READ_DELAY của chatStore.
const READ_DELAY = 300
// Đo trên mongo:7 với 300.000 tin: file của messages cùng các chỉ mục trên đĩa, sau khi chèn.
const BYTES_PER_MESSAGE = 370
// Đợt dồn: mỗi nhóm có ngần này người gửi vào nhóm (một phần năm), còn lại gửi vào cặp.
const GROUP_SENDERS = GROUP / 5
const QUIET_BETWEEN = TRIAL ? 3 : 30
const RUN = `tai ${Date.now()}`
const PAIR = 'riêng'
const CROWDED = 'nhóm'
const freeMB = () => Number(/MemAvailable:\s+(\d+)/.exec(readFileSync('/proc/meminfo', 'utf8'))[1]) / 1024
const powerProfile = () => {
  try { return readFileSync('/sys/firmware/acpi/platform_profile', 'utf8').trim() } catch { return 'không đọc được' }
}
const machine = (lowest) => `RAM còn trống thấp nhất ${lowest.toFixed(0)} MB trên ${(totalmem() / 2 ** 20).toFixed(0)} MB, ${cpus().length} CPU; máy đo dùng ${(process.memoryUsage().rss / 2 ** 20).toFixed(0)} MB; chế độ nguồn ${powerProfile()}`

async function prepareCrowd() {
  await signIn()
  const half = USERS / 2
  befriendPairs(half)
  const pairOf = []
  await pool(half, 10, async (n) => {
    const { status, data } = await call(n, 'POST', '/api/conversations/direct', { userId: ids[n + half] })
    if (status !== 200) throw new Error(`mở cuộc trò chuyện lỗi ${status}`)
    pairOf[n] = pairOf[n + half] = data.id
  })
  const total = half * OLD_PER_PAIR + GROUPS * OLD_PER_GROUP
  console.log(`chèn ${total} tin cũ: cần khoảng ${Math.ceil((total * BYTES_PER_MESSAGE) / 1e6)} MB cho database, thêm nhật ký sao chép tới 128 MB`)
  const started = performance.now()
  oldMessages(OLD_PER_PAIR)
  const groups = Array.from({ length: GROUPS }, (_, g) => ({ id: randomUUID(), members: Array.from({ length: GROUP }, (_, k) => g * GROUP + k) }))
  insertGroups(groups, OLD_PER_GROUP)
  const groupOf = NO_GROUPS ? [] : Array.from({ length: USERS }, (_, u) => groups[Math.floor(u / GROUP)].id)
  const [old, size] = mongo(`const stats = db.stats()
    return [db.messages.countDocuments({ conversationId: { $in: ${list([...new Set([...pairOf, ...groupOf])])} } }), stats.storageSize + stats.indexSize]`)
  console.log(`  xong trong ${((performance.now() - started) / 1000).toFixed(0)} giây, database ${(size / 1e6).toFixed(0)} MB; ${GROUPS} nhóm ${GROUP} người`)
  // Thiếu là chèn hỏng, thừa là stack này đã chạy steady hoặc burst: cả hai đều làm sai số seq mà máy đo giả định.
  if (old !== total) throw new Error(`có ${old} tin trong các cuộc trò chuyện, cần đúng ${total} tin cũ: cần stack mới`)
  return { pairOf, groupOf }
}

// Cặp [seq, lúc] nối đuôi trong một mảng số, seq tăng dần: lúc đầu tiên đã có số từ seq trở lên.
const firstAt = (list, seq) => {
  for (let i = 0; i < (list?.length ?? 0); i += 2) if (list[i] >= seq) return list[i + 1]
}
const rise = (list, seq, at) => {
  if (!list.length || seq > list[list.length - 2]) list.push(seq, at)
}

// steady, burst: một luồng không đủ cho 1000 người khi CPU chạy chậm. Luồng chính giữ nhịp gửi, POST, chấm và đối chiếu
// database; WORKERS luồng giữ người (vé, socket, tín hiệu, lời gọi đọc). Người u thuộc luồng u % WORKERS.
const WORKERS = 6
// Thời điểm của các luồng được trừ cho nhau: hrtime chung cho cả tiến trình, performance.now() thì không.
const now = () => Number(process.hrtime.bigint()) / 1e6

// Mỗi người một kết nối và một cuộc đang mở (số chẵn: cuộc riêng, số lẻ: nhóm), phản ứng với tín hiệu như app.
function person(u, { pairOf, groupOf }) {
  const pair = { id: pairOf[u], kind: PAIR, old: OLD_PER_PAIR }
  const group = { id: groupOf[u], kind: CROWDED, old: OLD_PER_GROUP }
  // GROUPS=no: ai cũng mở cuộc riêng, không có cuộc thứ hai.
  const [open, aside] = NO_GROUPS ? [pair, { kind: CROWDED, old: 0 }] : u % 2 ? [group, pair] : [pair, group]
  return {
    u,
    // loaded: tin liền nhau cuối cùng đã có của cuộc đang mở; top: seq mới nhất đã biết của cuộc kia.
    open: { ...open, loaded: open.old, readUp: 0 },
    aside: { ...aside, top: aside.old },
    // Nội dung đã có ở cuộc đang mở, theo chữ; các trang size=1 của cuộc kia; PUT read được trả 204; Đã xem của người khác.
    got: new Map(),
    seen: [],
    reads: [],
    receipts: new Map(),
    signals: new Set(),
    running: new Set(),
    again: new Set(),
  }
}

// Mọi lời gọi bắt đầu từ net.from đều được tính, vào net[into].
const timer = (net, into) => async (name, expected, p, method, path, body) => {
  const counted = now() >= net.from
  const table = net[into]
  net.flying++
  const answer = await call(p.u, method, path, body)
  net.flying--
  net.last = now()
  if (counted) {
    const row = (table[name] ??= { times: [], bad: {} })
    row.times.push(answer.ms)
    if (![expected].flat().includes(answer.status)) row.bad[answer.status] = (row.bad[answer.status] ?? 0) + 1
  }
  return answer
}

// ---- Luồng giữ người ----
async function crowdWorker() {
  const loop = monitorEventLoopDelay({ resolution: 10 })
  loop.enable()
  const { prep, us } = workerData
  const frames = new Int32Array(workerData.frames)
  workerData.ids.forEach((id, u) => (ids[u] = id))
  workerData.tokens.forEach((token, u) => (tokens[u] = token))
  const indexOf = new Map(ids.map((id, u) => [id, u]))
  const openOf = (u) => (u % 2 && !NO_GROUPS ? prep.groupOf : prep.pairOf)[u]
  const people = new Map(us.map((u) => [u, person(u, prep)]))
  const net = { calls: {}, strangers: 0, repeated: 0, dropped: 0, doubled: new Set(), from: Infinity, busy: new Set(), flying: 0, last: now() }
  net.timed = timer(net, 'calls')

  net.keep = (p, item, at) => {
    const known = p.got.get(item.text)
    if (!known) p.got.set(item.text, { seq: item.seq, at })
    else if (known.seq !== item.seq) net.doubled.add(`${p.u} ${item.text}`)
  }

  // Cuộc đang mở: after tới khi đủ, rồi sau READ_DELAY báo Đã xem tin mới nhất của người khác.
  async function opened(p) {
    const path = `/api/conversations/${p.open.id}`
    let top = 0
    for (;;) {
      const from = p.open.loaded
      const { status, data } = await net.timed(`GET after ${p.open.kind}`, 200, p, 'GET', `${path}/messages?after=${from}`)
      if (status !== 200) return
      const at = now()
      const page = new Set()
      for (const item of data.items) {
        if (page.has(item.seq)) net.doubled.add(`${p.u} ${item.text}`)
        page.add(item.seq)
        p.open.loaded = Math.max(p.open.loaded, item.seq)
        net.keep(p, item, at)
        if (item.senderId !== ids[p.u]) top = Math.max(top, item.seq)
      }
      if (!data.items.length || p.open.loaded >= data.lastSeq) break
    }
    if (top <= p.open.readUp) return
    await sleep(READ_DELAY)
    const put = await net.timed(`PUT đã xem ${p.open.kind}`, 204, p, 'PUT', `${path}/read`, { seq: top })
    if (put.status !== 204) return
    p.open.readUp = top
    p.reads.push(top, now())
  }

  // Cuộc không mở: chỉ lấy tin mới nhất cho dòng trong danh sách, không báo Đã xem.
  async function aside(p) {
    const { status, data } = await net.timed(`GET size=1 ${p.aside.kind}`, 200, p, 'GET', `/api/conversations/${p.aside.id}/messages?size=1`)
    if (status !== 200 || !data.items.length) return
    const seq = data.items.at(-1).seq
    p.aside.top = Math.max(p.aside.top, seq)
    rise(p.seen, seq, now())
  }

  // Tín hiệu tới lúc đang lấy hoặc đang báo cho cùng cuộc thì gộp vào lượt kế.
  function wake(p, work) {
    if (p.running.has(work)) return void p.again.add(work)
    p.running.add(work)
    const job = (async () => {
      do {
        p.again.delete(work)
        await work(p)
      } while (p.again.has(work))
      p.running.delete(work)
    })().finally(() => net.busy.delete(job))
    net.busy.add(job)
  }

  // Câu trả lời của chính mình: nối liền thì có luôn, hở thì lấy phần giữa.
  function ownAnswer(p, id, seq, text) {
    if (id !== p.open.id) return void (p.aside.top = Math.max(p.aside.top, seq))
    net.keep(p, { seq, text }, now())
    if (seq === p.open.loaded + 1) p.open.loaded = seq
    else if (seq > p.open.loaded) wake(p, opened)
  }

  parentPort.on('message', async (m) => {
    if (m.type === 'own') return ownAnswer(people.get(m.u), m.id, m.seq, m.text)
    if (m.type === 'round') {
      net.calls = {}
      net.from = m.from
      return parentPort.postMessage(true)
    }
    if (m.type === 'status') return parentPort.postMessage({ busy: net.busy.size, flying: net.flying, last: net.last })
    if (m.type === 'data') {
      const { calls, strangers, repeated, dropped, doubled } = net
      const data = [...people.values()].map(({ running, again, ...p }) => p)
      return parentPort.postMessage({ people: data, calls, strangers, repeated, dropped, doubled })
    }
    if (m.type === 'stop') {
      loop.disable()
      disconnectAll()
      await sleep(500)
      return parentPort.postMessage({ late: loop.percentile(99) / 1e6, max: loop.max / 1e6 })
    }
  })

  await pool(us.length, Math.ceil(50 / WORKERS), async (k) => {
    const u = us[k]
    const p = people.get(u)
    // Vé sống 30 giây, nên xin xong là mở ngay.
    const { status, data } = await call(u, 'POST', '/api/notifications/ws-tickets')
    if (status !== 201) throw new Error(`xin vé ${status}`)
    const { socket, opened: ready } = openSocket(data.ticket, {
      message({ type, data }) {
        if (!type.startsWith('chat.')) return
        const at = now()
        Atomics.add(frames, 0, 1)
        net.last = at
        const { conversationId, seq } = data
        if (conversationId !== p.open.id && conversationId !== p.aside.id) return void net.strangers++
        if (type === 'chat.message') {
          const key = `${conversationId}/${seq}`
          if (p.signals.has(key)) net.repeated++
          p.signals.add(key)
          if (conversationId === p.open.id) {
            if (seq > p.open.loaded) wake(p, opened)
          } else if (seq > p.aside.top) wake(p, aside)
        }
        if (type === 'chat.receipts') {
          for (const it of data.receipts) {
            // Chỉ giữ Đã xem của người đang mở đúng cuộc này.
            const v = indexOf.get(it.userId)
            if (v === undefined || v === u || openOf(v) !== conversationId) continue
            let list = p.receipts.get(v)
            if (!list) p.receipts.set(v, (list = []))
            rise(list, it.readSeq, at)
          }
        }
      },
      close() { if (!stopping) net.dropped++ },
    })
    sockets.push(socket)
    await ready
  })
  parentPort.postMessage('ready')
}

// ---- Luồng chính ----
const workers = []
const answerOf = (worker) => new Promise((done) => worker.once('message', done))
const ask = (message) => Promise.all(workers.map((worker) => {
  const answer = answerOf(worker)
  worker.postMessage(message)
  return answer
}))

async function connect(prep) {
  const frames = new Int32Array(new SharedArrayBuffer(4))
  const net = { people: Array.from({ length: USERS }, (_, u) => person(u, prep)), strangers: 0, repeated: 0, dropped: 0, doubled: new Set(), calls: {}, mainCalls: {}, from: Infinity, flying: 0, last: now() }
  net.frames = () => Atomics.load(frames, 0)
  net.timed = timer(net, 'mainCalls')
  net.own = (p, id, seq, text) => workers[p.u % WORKERS].postMessage({ type: 'own', u: p.u, id, seq, text })
  net.round = async (from) => {
    net.mainCalls = {}
    net.from = from
    await ask({ type: 'round', from })
  }
  net.status = async () => (await ask({ type: 'status' })).reduce(
    (all, it) => ({ busy: all.busy + it.busy, flying: all.flying + it.flying, last: Math.max(all.last, it.last) }),
    { busy: 0, flying: net.flying, last: net.last })
  // Lấy dữ liệu thô của các luồng về để chấm.
  net.collect = async () => {
    const all = await ask({ type: 'data' })
    net.strangers = net.repeated = net.dropped = 0
    net.doubled = new Set()
    net.calls = {}
    for (const calls of [net.mainCalls, ...all.map((it) => it.calls)]) {
      for (const [name, { times, bad }] of Object.entries(calls)) {
        const row = (net.calls[name] ??= { times: [], bad: {} })
        for (const time of times) row.times.push(time)
        for (const [status, n] of Object.entries(bad)) row.bad[status] = (row.bad[status] ?? 0) + n
      }
    }
    for (const it of all) {
      net.strangers += it.strangers
      net.repeated += it.repeated
      net.dropped += it.dropped
      it.doubled.forEach((key) => net.doubled.add(key))
      for (const p of it.people) Object.assign(net.people[p.u], p)
    }
  }
  // Ngắt kết nối, dừng các luồng, trả true nếu không luồng nào trễ vòng lặp quá mức.
  net.stop = async () => {
    const loops = await ask({ type: 'stop' })
    await Promise.all(workers.splice(0).map((worker) => worker.removeAllListeners('exit').terminate()))
    const late = Math.max(...loops.map((it) => it.late))
    console.log(`  máy đo, ${WORKERS} luồng giữ người: trễ vòng lặp p99 tệ nhất=${late.toFixed(1)}ms max=${Math.max(...loops.map((it) => it.max)).toFixed(1)}ms${late > OWN_LAG_MS ? ' — SỐ ĐO KHÔNG ĐÁNG TIN' : ''}`)
    return late <= OWN_LAG_MS
  }

  const started = performance.now()
  await Promise.all(Array.from({ length: WORKERS }, (_, w) => {
    const us = net.people.filter((p) => p.u % WORKERS === w).map((p) => p.u)
    const worker = new Worker(__filename, { argv: process.argv.slice(2), workerData: { prep, us, ids, tokens, frames: frames.buffer } })
    const fail = (why) => {
      console.error(`FAIL luồng giữ người: ${why}`)
      process.exit(1)
    }
    worker.on('error', (e) => fail(e.message)).on('exit', (code) => fail(`thoát sớm, mã ${code}`))
    workers.push(worker)
    return answerOf(worker)
  }))
  console.log(`mở ${USERS} kết nối trong ${((performance.now() - started) / 1000).toFixed(1)} giây`)
  await sleep(1000)
  return net
}

const membersOf = (net, id) => net.people.filter((p) => p.open.id === id || p.aside.id === id)

async function steady(prep) {
  const net = await connect(prep)
  const members = new Map([...new Set([...prep.pairOf, ...prep.groupOf])].map((id) => [id, membersOf(net, id)]))
  const kinds = NO_GROUPS ? [PAIR] : [PAIR, CROWDED]
  // Năm tin thì bốn vào cặp, một vào nhóm; quay vòng người gửi và nhóm, nên không ai tới 60 tin một phút (FR-005).
  const pick = (n) => {
    if (NO_GROUPS) return { from: n % USERS, id: prep.pairOf[n % USERS], kind: PAIR }
    const g = Math.floor(n / 5)
    if (n % 5 !== 4) {
      const from = (n - g) % USERS
      return { from, id: prep.pairOf[from], kind: PAIR }
    }
    const from = (g % GROUPS) * GROUP + (Math.floor(g / GROUPS) % GROUP)
    return { from, id: prep.groupOf[from], kind: CROWDED }
  }
  // Đã xem tới muộn quá nửa khoảng giữa hai tin của một cặp là của tin sau: tín hiệu của tin này đã mất.
  const LOST_MS = ((USERS / RATE) * 1000) / 2
  const reader = (m, p) => p.u !== m.from && p.open.id === m.id
  const contentAt = (m, p) => {
    if (p.open.id !== m.id) return firstAt(p.seen, m.seq)
    const found = p.got.get(m.text)
    return found?.seq === m.seq ? found.at : undefined
  }
  const readAt = (m, p) => firstAt(p.reads, m.seq)
  const receiptAt = (m, p) => firstAt(net.people[m.from].receipts.get(p.u), m.seq)
  const arrived = (m) => members.get(m.id).every((p) => p.u === m.from
    || (contentAt(m, p) !== undefined && (!reader(m, p) || receiptAt(m, p) !== undefined)))

  let lowest = freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, freeMB())), 1000)
  const sentAt = Array.from({ length: USERS }, () => [])
  let passed = true
  let valid = true
  let n = 0

  async function send(message, at) {
    const clientMessageId = randomUUID()
    const p = net.people[message.from]
    sentAt[message.from].push(at)
    const { status, data } = await net.timed(`POST gửi tin ${message.kind}`, 201, p, 'POST', `/api/conversations/${message.id}/messages`, { clientMessageId, text: message.text })
    if (status !== 201) return
    message.answered = now()
    message.seq = data.seq
    sent.push([message.id, ids[message.from], clientMessageId, data.seq])
    net.own(p, message.id, data.seq, message.text)
  }

  for (const round of [1, 2]) {
    const messages = []
    const posts = []
    const late = []
    const start = now()
    await net.round(start + WARMUP * 1000)
    let first
    let last
    let framesBefore
    for (let k = 0; k < (WARMUP + STEADY) * RATE; k++) {
      const due = start + (k * 1000) / RATE
      const wait = due - now()
      if (wait > 0) await sleep(wait)
      const at = now()
      const message = { ...pick(n), text: `${RUN} ${n}`, counted: k >= WARMUP * RATE }
      n++
      if (message.counted) {
        framesBefore ??= net.frames()
        first ??= at
        last = at
        late.push(at - due)
      }
      messages.push(message)
      posts.push(send(message, at))
    }
    const frames = (net.frames() - framesBefore) / STEADY
    await Promise.all(posts)
    const stored201 = messages.filter((m) => m.seq !== undefined)
    let waiting = stored201
    for (const end = Date.now() + 10_000; Date.now() < end; await sleep(500)) {
      await net.collect()
      if (!(waiting = waiting.filter((m) => !arrived(m))).length) break
    }
    // Chờ thêm để tín hiệu lặp hoặc đi lạc kịp tới.
    await sleep(2000)
    // Lời gọi còn dở (call bỏ sau 15 giây) cũng phải vào p95 và tỷ lệ lỗi của lượt; chờ thêm cho Đã xem của nó kịp tới.
    while ((await net.status()).busy) await sleep(2000)
    await net.collect()

    const rate = (late.length - 1) / ((last - first) / 1000)
    const kept = rate >= RATE * 0.99 && p95(late) <= OWN_LAG_MS
    valid &&= kept
    console.log(`lượt ${round}: nhịp gửi đạt ${rate.toFixed(1)}/${RATE} tin mỗi giây trong ${STEADY} giây, gửi trễ nhịp p95=${p95(late).toFixed(0)}ms max=${Math.max(...late).toFixed(0)}ms${kept ? '' : ' — MÁY ĐO KHÔNG GIỮ ĐƯỢC NHỊP'}`)
    const calls = Object.values(net.calls).reduce((sum, row) => sum + row.times.length, 0)
    console.log(`  tải: khoảng ${(calls / STEADY).toFixed(0)} lời gọi HTTP và ${frames.toFixed(0)} tin WebSocket mỗi giây`)
    for (const name of ['POST gửi tin', 'GET after', ...(NO_GROUPS ? [] : ['GET size=1']), 'PUT đã xem'].flatMap((it) => kinds.map((kind) => `${it} ${kind}`))) {
      const { times, bad } = net.calls[name] ?? { times: [], bad: {} }
      const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
      const ok = times.length > 0 && p95(times) <= LIMIT_MS && errors < 0.01
      passed &&= ok
      console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${name}: n=${times.length} ${quantiles(times)} lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)} (ngưỡng p95 ≤ ${LIMIT_MS}ms, lỗi < 1%)`)
    }

    const count = { [PAIR]: { content: [], receipt: [] }, [CROWDED]: { content: [], receipt: [] } }
    let noSignal = 0
    let lostContent = 0
    let lostPage = 0
    let noReceipt = 0
    for (const m of stored201) {
      for (const p of members.get(m.id)) {
        if (!p.signals.has(`${m.id}/${m.seq}`)) noSignal++
        if (p.u === m.from) continue
        const at = contentAt(m, p)
        if (at === undefined) p.open.id === m.id ? lostContent++ : lostPage++
        else if (m.counted) count[m.kind].content.push(at - m.answered)
        if (!reader(m, p) || readAt(m, p) === undefined) continue
        const took = receiptAt(m, p) - readAt(m, p)
        if (!(took <= LOST_MS)) noReceipt++
        if (m.counted && !Number.isNaN(took)) count[m.kind].receipt.push(took)
      }
    }
    for (const [key, label] of [['content', 'từ lúc POST trả lời tới lúc người nhận có tin'], ['receipt', 'từ lúc PUT read trả lời tới lúc người gửi có Đã xem']]) {
      for (const kind of kinds) {
        const times = count[kind][key]
        const ok = times.length > 0 && p95(times) <= NOTIFY_LIMIT_MS
        passed &&= ok
        console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${label}, ${kind}: n=${times.length} ${quantiles(times)} (ngưỡng p95 ≤ ${NOTIFY_LIMIT_MS}ms)`)
      }
    }
    const all = stored201.length > 0 && noSignal === 0 && lostContent === 0 && lostPage === 0 && noReceipt === 0
    passed &&= all
    console.log(`  ${all ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${stored201.length}/${messages.length} tin được lưu (kể cả làm nóng): thành viên không có tín hiệu ${noSignal}, mất nội dung ở cuộc đang mở ${lostContent}, mất ở cuộc kia (không trang nào tới seq đó) ${lostPage}, người gửi mất Đã xem (không tới, hoặc tới sau PUT read trả lời quá ${LOST_MS / 1000} giây) ${noReceipt}`)
  }
  clearInterval(memory)
  valid = (await net.stop()) && valid

  // Số tin nhiều nhất một tài khoản gửi trong 60 giây bất kỳ.
  const perMinute = Math.max(...sentAt.map((times) => Math.max(0, ...times.map((from, i) => times.filter((t, j) => j >= i && t - from < 60_000).length))))
  valid &&= perMinute <= 60
  const described = machine(lowest)
  // Đối chiếu database gọi mongosh đồng bộ, chặn vòng lặp: chạy sau khi đã thôi đo trễ của máy đo.
  const verify = () => {
    const top = net.people.flatMap((p) => (p.reads.length ? [[p.open.id, ids[p.u], p.open.readUp]] : []))
    const [twice, behind] = mongo(`
      const twice = db.messages.aggregate([{ $match: { conversationId: { $in: ${list([...members.keys()].filter(Boolean))} }, 'content.text': /^${RUN} / } },
        { $group: { _id: ['$conversationId', '$content.text'], n: { $sum: 1 } } }, { $match: { n: { $gt: 1 } } }], { allowDiskUse: true }).toArray().length
      const behind = ${JSON.stringify(top)}.filter(([c, u, n]) => !(Number(db.read_states.findOne({ conversationId: U(c), userId: U(u) })?.readSeq) >= n)).length
      return [twice, behind]`)
    const clean = net.doubled.size === 0 && twice === 0 && net.strangers === 0 && net.dropped === 0 && behind === 0
    console.log(`  ${clean ? 'ĐẠT ' : 'KHÔNG ĐẠT'} tin lặp: ở người nhận ${net.doubled.size}, trong database ${twice}; tín hiệu tới sai người ${net.strangers}; kết nối bị mất ${net.dropped}/${USERS}; con trỏ đã xem thấp hơn số đã được trả 204: ${behind}; tín hiệu chat.message lặp (được phép) ${net.repeated}`)
    const database = stored()
    console.log(`  một tài khoản gửi nhiều nhất ${perMinute} tin trong 60 giây (hạn 60); ${described}`)
    return passed && clean && database
  }
  return { verify, valid }
}

async function burst(prep) {
  const net = await connect(prep)
  let lowest = freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, freeMB())), 1000)
  const conversations = [...new Set([...prep.pairOf, ...prep.groupOf])]
  let passed = true
  let valid = true

  for (const round of [1, 2]) {
    if (round === 2) await sleep(QUIET_BETWEEN * 1000)
    await net.round(0)
    const answers = []
    const counts = { 409: 0, 503: 0, repeats: 0 }
    const failed = {}
    let first
    let last

    // Gửi một tin; 409 CONFLICT hoặc 503 thì gửi lại cùng clientMessageId sau 1, 2, 4... giây, không quá 60 giây.
    async function post(p, to, text) {
      const clientMessageId = randomUUID()
      const giveUp = now() + 60_000
      for (let wait = 1000; ; wait *= 2) {
        const { status, data, ms } = await net.timed('POST gửi tin', [200, 201], p, 'POST', `/api/conversations/${to.id}/messages`, { clientMessageId, text })
        answers.push(ms)
        if (status === 201 || status === 200) {
          sent.push([to.id, ids[p.u], clientMessageId, data.seq])
          return net.own(p, to.id, data.seq, text)
        }
        const busy = status === 409 && data?.code === 'CONFLICT'
        if (busy) counts[409]++
        if (status === 503) counts[503]++
        if ((!busy && status !== 503) || now() + wait > giveUp) {
          failed[status] = (failed[status] ?? 0) + 1
          return
        }
        await sleep(wait)
        counts.repeats++
      }
    }

    const posts = []
    const start = now()
    for (const p of net.people) {
      const due = start + (p.u * 1000) / USERS
      const wait = due - now()
      if (wait > 1) await sleep(wait)
      const inGroup = p.u % GROUP < GROUP_SENDERS
      const to = [p.open, p.aside].find((it) => it.kind === (inGroup ? CROWDED : PAIR))
      last = now()
      first ??= last
      posts.push(post(p, to, `${RUN} ${round} ${p.u}`))
    }
    await Promise.all(posts)
    const quiet = async () => {
      const { busy, flying, last } = await net.status()
      return flying === 0 && busy === 0 && now() - last >= 3000
    }
    for (const end = Date.now() + 120_000; Date.now() < end && !(await quiet()); ) await sleep(200)
    // Ai cũng mở cuộc còn lại: trang mới nhất.
    const view = []
    await pool(USERS, 50, async (u) => {
      const p = net.people[u]
      const { status, data } = await net.timed('GET mở cuộc kia', 200, p, 'GET', `/api/conversations/${p.aside.id}/messages`)
      view[u] = status === 200 ? data.items : []
    })
    await net.collect()

    const took = last - first
    const kept = took <= 1100
    valid &&= kept
    console.log(`lượt ${round}: ${USERS} lời gửi trong ${took.toFixed(0)} ms${kept ? '' : ' — MÁY ĐO KHÔNG GỬI KỊP TRONG 1 GIÂY'}`)
    const rows = mongo(`return db.messages.find({ conversationId: { $in: ${list(conversations)} }, 'content.text': { $not: /^tin cu so / } },
      { conversationId: 1, seq: 1, content: 1 }).toArray().map((it) => ({ id: str(it.conversationId), seq: Number(it.seq), text: it.content.text }))`)
    const fresh = rows.filter((it) => it.text.startsWith(`${RUN} ${round} `))
    const distinct = new Set(fresh.map((it) => it.text)).size
    const exact = rows.length === USERS * round && fresh.length === USERS && distinct === USERS
    const byConversation = Map.groupBy(rows, (it) => it.id)
    let missing = 0
    let extra = 0
    let lastContent = 0
    let noSignal = 0
    for (const p of net.people) {
      const inOpen = byConversation.get(p.open.id) ?? []
      for (const row of inOpen) {
        const found = p.got.get(row.text)
        if (found?.seq !== row.seq) missing++
        else if (row.text.startsWith(`${RUN} ${round} `) && !row.text.endsWith(` ${p.u}`)) lastContent = Math.max(lastContent, found.at - first)
      }
      // Nội dung của lượt đo mà database không có.
      const known = new Set(inOpen.map((it) => it.text))
      extra += [...p.got.keys()].filter((text) => text.startsWith(`${RUN} `) && !known.has(text)).length
      const newest = view[p.u].filter((it) => it.text.startsWith(`${RUN} `))
      const inAside = byConversation.get(p.aside.id) ?? []
      for (const row of inAside) {
        const times = newest.filter((it) => it.seq === row.seq && it.text === row.text).length
        if (times === 0) missing++
        else extra += times - 1
      }
      extra += Math.max(0, newest.length - new Set(newest.map((it) => it.text)).size)
      noSignal += [...inOpen, ...inAside].filter((row) => !p.signals.has(`${row.id}/${row.seq}`)).length
    }
    const ok = exact && missing === 0 && extra === 0 && net.doubled.size === 0
    passed &&= ok
    console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} database thêm ${fresh.length}/${USERS} tin của lượt (${distinct} chữ khác nhau, cộng dồn ${rows.length}/${USERS * round}); người nhận thiếu ${missing}, thừa ${extra}, lặp ${net.doubled.size}`)
    console.log(`  từ lời gửi đầu tới khi người cuối đang mở có nội dung: ${lastContent.toFixed(0)} ms; trả lời gửi tin: p95=${p95(answers).toFixed(0)}ms chậm nhất=${Math.max(...answers).toFixed(0)}ms (không đặt ngưỡng)`)
    console.log(`  409 CONFLICT ${counts[409]}, 503 ${counts[503]}, gửi lại ${counts.repeats} lần; bỏ cuộc hoặc lỗi khác theo mã ${JSON.stringify(failed)}; tín hiệu chat.message không tới ${noSignal} (được phép mất)`)
    const reads = Object.entries(net.calls).filter(([name]) => !name.startsWith('POST'))
    for (const [name, { times, bad }] of reads) console.log(`    ${name}: n=${times.length} ${quantiles(times)} ${JSON.stringify(bad)}`)
  }
  clearInterval(memory)
  valid = (await net.stop()) && valid
  const described = machine(lowest)
  const verify = () => {
    const clean = net.strangers === 0 && net.dropped === 0
    console.log(`  ${clean ? 'ĐẠT ' : 'KHÔNG ĐẠT'} tín hiệu tới sai người ${net.strangers}; kết nối bị mất ${net.dropped}/${USERS}`)
    const database = stored()
    console.log(`  ${described}`)
    return passed && clean && database
  }
  return { verify, valid }
}

// Không file nào được ở PROCESSING quá 30 giây; chờ tới khi hết hoặc có file quá hạn.
async function settled() {
  let waiting
  let stuck
  let ready
  let failed
  for (;;) {
    ;[waiting, stuck, ready, failed] = mongo(`${OURS()}
      const count = (more) => db.attachments.countDocuments({ conversationId: { $in: ours }, ...more })
      return [count({ status: 'PROCESSING' }),
        count({ status: 'PROCESSING', $or: [{ processingStartedAt: null }, { processingStartedAt: { $lt: new Date(Date.now() - 30000) } }] }),
        count({ status: 'READY' }), count({ status: 'FAILED' })]`)
    if (!waiting || stuck) break
    await sleep(1000)
  }
  const ok = stuck === 0 && failed === 0 && (TRIAL || ready > 0)
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ảnh: ${pictures} tin ảnh được gửi; file READY ${ready}, FAILED ${failed}, còn PROCESSING ${waiting}, kẹt quá 30 giây ${stuck}`)
  return ok
}

async function api() {
  const load = await watched(async () => ({
    ok: await measure(`${USERS} người, nghỉ 3-7 giây, ${SECONDS} giây (ngưỡng p95 ≤ ${LIMIT_MS}ms)`, SECONDS, { active: USERS, nextAction, done, limitMs: LIMIT_MS }),
  }))
  console.log(`  409 do cùng sửa nhóm (được phép, không tính lỗi): ${JSON.stringify(conflicts)}`)
  const unseen = NEW_ROWS.filter((name) => !names.has(name))
  if (unseen.length) console.log(`  ${TRIAL ? 'chưa' : 'KHÔNG ĐẠT: chưa'} có lượt nào của: ${unseen.join(', ')}`)
  const files = await settled()
  return stored() && files && load.ok && load.reliable && (TRIAL || !unseen.length)
}

// ---- video (TC-033, NFR-006) ----

const CLIPS = process.env.CLIPS || join(homedir(), '.cache', 'voyager-load-clips')
const SHORT_SECONDS = TRIAL ? 5 : 20
const LONG_SECONDS = TRIAL ? 5 : 180
const QUEUED = TRIAL ? 2 : 5
const PICTURE_LIMIT_S = 10

// Tạo một lần rồi dùng lại; ghi ra tên tạm để lần tạo dở không bị dùng.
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
// 1080p, có nhiễu và ghim 3,5 Mbit/giây để 180 giây ra khoảng 80 MB, dưới hạn 100 MiB.
const clip = (seconds) => made(`clip-${seconds}s.mp4`, ['-f', 'lavfi', '-i', `testsrc2=size=1920x1080:rate=30:duration=${seconds}`,
  '-f', 'lavfi', '-i', `sine=frequency=440:duration=${seconds}`, '-vf', 'noise=alls=12:allf=t', '-c:v', 'libx264', '-preset', 'veryfast',
  '-b:v', '3500k', '-maxrate', '3500k', '-bufsize', '7000k', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-shortest'])

const must = (answer, expected, what) => {
  if (answer.status !== expected) throw new Error(`${what} lỗi ${answer.status} ${answer.data?.code ?? ''}`)
  return answer.data
}
const put = async (url, body, type) => must(await direct(url, { method: 'PUT', headers: { 'Content-Type': type }, body }, 300_000), 200, 'tải file lên kho')

async function upload(path, kind, contentType, body) {
  const [slot] = must(await call(0, 'POST', `${path}/attachments`, { files: [{ kind, contentType, size: body.length }] }), 201, 'xin link tải').items
  await put(slot.uploadUrl, body, contentType)
  return slot.attachmentId
}
async function post(path, attachmentId) {
  const { seq } = must(await call(0, 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: '', attachmentIds: [attachmentId] }), 201, 'gửi tin có file')
  return { seq, at: performance.now() }
}
const statusOf = async (path, seq) => (await call(1, 'GET', `${path}/messages/${seq}`)).data?.attachments?.[0]
// Hỏi tới khi hết PROCESSING, quá hạn thì chờ thêm 30 giây: cần biết là chậm bao nhiêu, mà cả lệnh vẫn khoảng 6 phút.
async function until(read, from, limit) {
  for (;;) {
    const found = await read()
    const seconds = (performance.now() - from) / 1000
    if ((found && found.status !== 'PROCESSING') || seconds > limit + 30) return { status: found?.status ?? 'không đọc được', error: found?.error, seconds }
    await sleep(250)
  }
}
function judged(label, { status, error, seconds }, limit) {
  const ok = status === 'READY' && seconds <= limit
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${label}: ${status}${error ? ` ${error}` : ''} sau ${seconds.toFixed(1)} giây (ngưỡng ≤ ${limit} giây)`)
  return ok
}

// ffmpeg chạy đồng bộ: tạo clip trước, ngoài khoảng đo trễ của máy đo.
function prepareVideo() {
  const short = clip(SHORT_SECONDS)
  const long = clip(LONG_SECONDS)
  const picture = made('picture-12mp.jpg', ['-f', 'lavfi', '-i', 'testsrc2=size=4000x3000:duration=1', '-frames:v', '1', '-q:v', '5'])
  const size = (file) => `${(file.length / 1e6).toFixed(1)} MB`
  console.log(`clip ${SHORT_SECONDS} giây ${size(short)}, clip ${LONG_SECONDS} giây ${size(long)}, ảnh 4000×3000 ${size(picture)}`)
  return { short, long, picture }
}

async function video({ short, long, picture }) {
  befriendPairs(1)
  const path = `/api/conversations/${must(await call(0, 'POST', '/api/conversations/direct', { userId: ids[1] }), 200, 'mở cuộc trò chuyện').id}`
  let lowest = freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, freeMB())), 1000)

  let passed = true
  for (const [seconds, body] of [[SHORT_SECONDS, short], [LONG_SECONDS, long]]) {
    const { seq, at } = await post(path, await upload(path, 'VIDEO', 'video/mp4', body))
    const limit = seconds + 30
    passed = judged(`video ${seconds} giây, từ lúc gửi tới lúc người kia xem được`, await until(() => statusOf(path, seq), at, limit), limit) && passed
  }

  const slots = []
  for (let n = 0; n < QUEUED; n++) slots.push(await upload(path, 'VIDEO', 'video/mp4', long))
  const queued = []
  for (const slot of slots) queued.push(await post(path, slot))
  // Ảnh chat và ảnh đại diện gửi ngay trong lúc các video đang chờ.
  const chat = async () => {
    const { seq, at } = await post(path, await upload(path, 'IMAGE', 'image/jpeg', picture))
    return until(() => statusOf(path, seq), at, PICTURE_LIMIT_S)
  }
  const avatar = async () => {
    const ticket = must(await call(0, 'POST', '/api/users/me/avatar/tickets', { contentType: 'image/jpeg', contentLength: picture.length }), 201, 'xin link ảnh đại diện')
    await put(ticket.uploadUrl, picture, 'image/jpeg')
    must(await call(0, 'POST', `/api/users/me/avatar/tickets/${ticket.ticketId}/confirm`), 202, 'xác nhận ảnh đại diện')
    const at = performance.now()
    return until(async () => (await call(0, 'GET', '/api/users/me')).data?.avatar, at, PICTURE_LIMIT_S)
  }
  const [chatDone, avatarDone] = await Promise.all([chat(), avatar()])
  passed = judged(`ảnh chat 12 megapixel khi ${QUEUED} video đang chờ`, chatDone, PICTURE_LIMIT_S) && passed
  passed = judged(`ảnh đại diện 12 megapixel khi ${QUEUED} video đang chờ`, avatarDone, PICTURE_LIMIT_S) && passed
  // Không chờ 5 video xong: chỉ xem chúng đang ở đâu.
  const states = []
  for (const { seq } of queued) states.push((await statusOf(path, seq))?.status ?? 'không đọc được')
  clearInterval(memory)
  const count = (status) => states.filter((it) => it === status).length
  const clean = count('READY') + count('PROCESSING') === QUEUED
  console.log(`  ${clean ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${QUEUED} video xếp hàng sau khi hai ảnh xong: READY ${count('READY')}, PROCESSING ${count('PROCESSING')}, khác ${QUEUED - count('READY') - count('PROCESSING')}`)
  console.log(`  ${cpus().length} CPU ${cpus()[0].model.trim()}; ${machine(lowest)}`)
  // Hàng đợi đã trống thì hai ảnh không chứng minh được là không phải chờ; đã vượt ngưỡng hay FAILED thì vẫn là không đạt.
  const valid = !passed || !clean || count('PROCESSING') > 0
  if (!valid) console.log('  không còn video nào chờ khi hai ảnh xong')
  return { ok: passed && clean, valid }
}

// ---- search (TC-034, NFR-007) ----

const SHARED = 10
const CONVERSATIONS = TRIAL ? 60 : 5000
const EACH = TRIAL ? 20 : 200
const PER = TRIAL ? 50 : 200
const TWO_EVERY = TRIAL ? 100 : 1000
const ROUNDS = TRIAL ? 12 : 100
const PAGE = 20
// Độ mới: FRESH_RATE tin một giây, cứ FRESH_EVERY tin thì một tin được hỏi tới khi tìm thấy.
const FRESH_RATE = TRIAL ? 5 : 50
const FRESH_SAMPLES = TRIAL ? 10 : 100
const FRESH_EVERY = TRIAL ? 5 : 10
const FRESH_LIMIT_MS = 2000
// Cuộc của riêng người tìm đứng sau nhóm chung; còn lại là của người khác, không ai trong số người tìm ở trong.
const OWN_END = SHARED + (TRIAL ? 4 : 20) * (EACH - SHARED)

function prepareMessages() {
  const { 'phổ biến': common, 'hiếm': rare, '2 ký tự': two } = SEARCH_WORDS
  const total = CONVERSATIONS * PER
  console.log(`chèn ${total} tin trong ${CONVERSATIONS} cuộc: cần khoảng ${Math.ceil((total * BYTES_PER_MESSAGE) / 1e6)} MB cho database, thêm chỉ mục của Elasticsearch`)
  const started = performance.now()
  // Người trò chuyện cùng là tài khoản có thật trong user-service (không cần đăng nhập): tìm theo tên phải hỏi tên họ.
  const peers = Array.from({ length: EACH - SHARED }, () => randomUUID())
  sql(`insert into users (user_id, email, display_name, language, currency)
       values ${peers.map((id, n) => `('${id}', 'tim-${id}@example.test', 'Nguoi Tim ${n}', 'vi', 'VND')`).join(',')};`)
  // changedAt là lúc chèn, không phải sentAt: recommend-service chỉ đọc tin đổi từ mốc đối chiếu trước đó.
  const [shared, size, count, conversations] = mongo(`
    const now = Date.now()
    const me = ${JSON.stringify(ids)}
    const peers = ${JSON.stringify(peers)}
    const rows = []
    for (let n = 1; n <= ${SHARED}; n++) rows.push({ kind: 'GROUP', users: me })
    for (const id of me) for (const peer of peers) rows.push({ kind: 'DIRECT', users: [id, peer].sort() })
    while (rows.length < ${CONVERSATIONS}) rows.push({ kind: 'GROUP', users: [str(UUID()), str(UUID())] })
    const shared = []
    let batch = []
    rows.forEach((row, index) => {
      const n = index + 1
      const id = UUID()
      const users = row.users.map(U)
      const group = row.kind === 'GROUP'
      if (n <= ${SHARED}) shared.push(str(id))
      db.conversations.insertOne({ _id: id, kind: row.kind, version: L(0), rev: L(0), lastSeq: L(${PER}),
        lastMessageAt: new Date(now - n * 1000), createdAt: new Date(now),
        ...(group
          ? { name: 'Nhóm tìm ' + (n <= 3 || (n > ${OWN_END} && n % 2 === 0) ? '${common} ' : '') + n, createdBy: users[0], clientRequestId: UUID() }
          : { directKey: row.users.join(':') }),
        members: users.map((userId, k) => ({ userId, role: group && !k ? 'ADMIN' : 'MEMBER', joinedSeq: L(0), joinedPosition: k, joinedAt: new Date(now) })) })
      insert('read_states', users.map((userId) => ({ conversationId: id, userId, deliveredSeq: L(${PER}), readSeq: L(${PER}), muted: false })))
      for (let s = 1; s <= ${PER}; s++) {
        const text = 'tin tim so ' + ((n - 1) * ${PER} + s) + (s % 3 === 0 ? ' ${common}' : '')
          + (((n - 1) * ${PER} + s) % ${TWO_EVERY} === 7 ? ' ${two}' : '')
          + (s === ${PER / 2} && (n <= ${SHARED} || (n > ${OWN_END} && n <= ${OWN_END + SHARED})) ? ' ${rare}' : '')
        batch.push({ conversationId: id, seq: L(s), senderId: users[s % users.length], clientMessageId: UUID(), kind: 'TEXT',
          content: { text }, sentAt: new Date(now - (${PER} - s) * 60000 - n * 1000), changedAt: new Date() })
        if (batch.length === 10000) { insert('messages', batch); batch = [] }
      }
    })
    insert('messages', batch)
    const stats = db.stats()
    return [shared, stats.storageSize + stats.indexSize, db.messages.estimatedDocumentCount(), db.conversations.estimatedDocumentCount()]`)
  console.log(`  xong trong ${((performance.now() - started) / 1000).toFixed(0)} giây, database ${(size / 1e6).toFixed(0)} MB; cả database có ${count} tin trong ${conversations} cuộc`)
  return shared
}

// Chờ tới khi Search index có đủ tin của các cuộc có người tìm (chỉ đếm cuộc của mình: stack có thể còn dữ liệu cũ).
async function indexed(conversations, total) {
  const query = JSON.stringify({ query: { terms: { conversationId: conversations } } })
  const count = () => JSON.parse(execFileSync('docker', ['exec', '-i', RECOMMEND_ES_CONTAINER, 'curl', '-s',
    '-H', 'Content-Type: application/json', '--data-binary', '@-', 'http://localhost:9200/messages/_count'], { input: query, encoding: 'utf8' })).count ?? 0
  const started = performance.now()
  for (let have = count(); have < total; have = count()) {
    if (performance.now() - started > 3_600_000) throw new Error(`Search index mới có ${have}/${total} tin sau 60 phút`)
    console.log(`  Search index: ${have}/${total} tin`)
    await sleep(30_000)
  }
  console.log(`  Search index đủ ${total} tin sau ${((performance.now() - started) / 1000).toFixed(0)} giây chờ`)
}

// Chèn tin và đếm sẵn kết quả đúng: mongosh chạy đồng bộ nên làm trước khoảng đo.
async function prepareSearch() {
  const shared = prepareMessages()
  const { 'phổ biến': common, 'hiếm': rare, '2 ký tự': two } = SEARCH_WORDS
  // Mỗi người: cuộc mình ở trong, và số tin, số nhóm đúng ra phải tìm thấy.
  const { own, counts, searchable, total } = mongo(`${OURS()}
    const me = ${JSON.stringify(ids)}
    const words = ${JSON.stringify([common, rare, two])}
    const hits = new Map()
    for (let w = 0; w < words.length; w++) {
      for (const it of db.messages.aggregate([{ $match: { conversationId: { $in: ours }, 'content.text': { $regex: words[w] } } },
        { $group: { _id: '$conversationId', n: { $sum: 1 } } }], { allowDiskUse: true }).toArray()) {
        const id = str(it._id)
        if (!hits.has(id)) hits.set(id, [0, 0, 0])
        hits.get(id)[w] = it.n
      }
    }
    const own = me.map(() => [])
    const counts = me.map(() => [0, 0, 0, 0])
    db.conversations.find({ _id: { $in: ours } }, { name: 1, 'members.userId': 1 }).forEach((c) => {
      const id = str(c._id)
      for (const member of c.members) {
        const u = me.indexOf(str(member.userId))
        if (u < 0) continue
        own[u].push(id)
        const found = hits.get(id) ?? [0, 0, 0]
        for (let w = 0; w < 3; w++) counts[u][w] += found[w]
        if (String(c.name ?? '').includes(words[0])) counts[u][3]++
      }
    })
    return { own, counts, searchable: ours.map(str), total: db.messages.countDocuments({ conversationId: { $in: ours }, kind: 'TEXT', recalledAt: { $exists: false } }) }`)
  const mineIds = own.map((list) => new Set(list))
  const expected = counts.map(([a, b, c, groups]) => ({ [common]: [a, groups], [rare]: [b, 0], [two]: [c, 0], [SEARCH_WORDS['không có']]: [0, 0] }))
  console.log(`  mỗi người ở ${mineIds[0].size} cuộc; người thứ nhất phải thấy: ${Object.entries(SEARCH_WORDS).map(([kind, w]) => `${kind} ${expected[0][w][0]} tin`).join(', ')}`)
  await indexed(searchable, total)
  return { mineIds, expected, shared }
}

// Từ lúc POST trả lời tới lúc một lượt tìm thấy đúng tin đó; quá 30 giây coi là không tìm thấy.
async function freshness(shared) {
  const posts = []
  const times = []
  let missing = 0
  let refused = 0
  const run = Date.now()
  async function once(n) {
    const u = n % USERS
    const token = `moi${run}n${String(n).padStart(4, '0')}z`
    const { status } = await call(u, 'POST', `/api/conversations/${shared[n % shared.length]}/messages`, { clientMessageId: randomUUID(), text: `tin tim moi ${token}` })
    const answered = performance.now()
    if (status !== 201) return void refused++
    if (n % FRESH_EVERY) return
    while (performance.now() - answered < 30_000) {
      const found = await call(u, 'POST', '/api/conversations/search', { q: token })
      if (found.data?.messages?.length) return void times.push(performance.now() - answered)
      await sleep(100)
    }
    missing++
  }
  const start = performance.now()
  for (let n = 0; n < FRESH_SAMPLES * FRESH_EVERY; n++) {
    const wait = start + (n * 1000) / FRESH_RATE - performance.now()
    if (wait > 0) await sleep(wait)
    posts.push(once(n))
  }
  const rate = (posts.length - 1) / ((performance.now() - start) / 1000)
  await Promise.all(posts)
  // Không tìm thấy là chậm vô hạn khi tính p95.
  const all = [...times, ...Array(missing).fill(Infinity)]
  const ok = refused === 0 && rate >= FRESH_RATE * 0.99 && all.length === FRESH_SAMPLES && p95(all) <= FRESH_LIMIT_MS
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} độ mới ở ${rate.toFixed(1)}/${FRESH_RATE} tin mỗi giây: ${times.length}/${FRESH_SAMPLES} tin tìm thấy, không thấy ${missing}, gửi bị từ chối ${refused}; ${quantiles(times)} (ngưỡng p95 ≤ ${FRESH_LIMIT_MS}ms)`)
  return ok
}

async function search({ mineIds, expected, shared }) {
  let leaked = 0
  let wrong = 0
  async function once(u, word, times, bad) {
    const { ms, status, data } = await call(u, 'POST', '/api/conversations/search', { q: word })
    times.push(ms)
    if (status !== 200) return void (bad[status] = (bad[status] ?? 0) + 1)
    const seen = [...data.conversations.map((it) => it.id), ...data.messages.map((it) => it.conversation.id)]
    leaked += seen.filter((id) => !mineIds[u].has(id)).length
    const [messages, groups] = expected[u][word]
    const right = !data.messagesUnavailable && data.messages.length === Math.min(PAGE, messages) && (data.nextCursor !== null) === messages > PAGE
      && data.conversations.length === Math.min(PAGE, groups) && data.messages.every((it) => it.snippet.includes(word))
    if (!right) wrong++
  }

  let passed = true
  for (const level of [1, USERS]) {
    for (const [kind, word] of Object.entries(SEARCH_WORDS)) {
      const times = []
      const bad = {}
      await Promise.all(Array.from({ length: level }, async (_, u) => {
        for (let k = 0; k < Math.ceil(ROUNDS / level); k++) await once(u, word, times, bad)
      }))
      const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
      const ok = p95(times) <= LIMIT_MS && errors < 0.01
      passed &&= ok
      console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${level} người, từ ${kind}: n=${times.length} ${quantiles(times)} lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)} (ngưỡng p95 ≤ ${LIMIT_MS}ms)`)
    }
  }
  console.log(`  ${leaked === 0 ? 'ĐẠT ' : 'KHÔNG ĐẠT'} cuộc người tìm không ở trong mà có trong câu trả lời: ${leaked}`)
  console.log(`  ${wrong === 0 ? 'ĐẠT ' : 'KHÔNG ĐẠT'} câu trả lời thiếu, thừa kết quả hoặc đoạn trích không có từ khoá: ${wrong}`)
  const fresh = await freshness(shared)
  console.log(`  ${cpus().length} CPU; ${machine(freeMB())}`)
  return { ok: passed && leaked === 0 && wrong === 0 && fresh }
}

;(async () => {
  if (!isMainThread) return crowdWorker()
  noteValues()
  if (TRIAL) console.log('CHẠY THỬ với số nhỏ: không phải bằng chứng')
  const started = performance.now()
  let prep
  if (CROWD) prep = await prepareCrowd()
  else if (MODE === 'video') {
    await signIn()
    prep = prepareVideo()
  } else if (MODE === 'search') {
    await signIn()
    prep = await prepareSearch()
  }
  else await (MODE === 'api' ? prepare() : signIn())
  // Phần chuẩn bị gọi ffmpeg, psql, mongosh đồng bộ nhiều giây: để vòng lặp kịp nhận các kết nối máy chủ đã đóng trong lúc đó.
  await sleep(1000)
  recalledBefore = mongo(`${OURS()}
    return db.messages.countDocuments({ conversationId: { $in: ours }, recalledAt: { $exists: true } })`)
  console.log(`chuẩn bị mất ${((performance.now() - started) / 1000).toFixed(0)} giây`)
  let passed
  if (CROWD) {
    const result = await watched(() => (MODE === 'steady' ? steady : burst)(prep), OWN_LAG_MS)
    const ok = result.verify()
    if (!result.valid || !result.reliable) {
      console.log(`KẾT QUẢ ${MODE}: KHÔNG HỢP LỆ (máy đo), không tính đạt hay không đạt`)
      process.exitCode = 3
      return
    }
    passed = ok
  } else if (MODE === 'api') passed = await api()
  else if (MODE === 'video') {
    const result = await watched(() => video(prep), OWN_LAG_MS)
    if (!result.valid || !result.reliable) {
      console.log('KẾT QUẢ video: KHÔNG HỢP LỆ (máy đo hoặc hàng đợi), không tính đạt hay không đạt')
      process.exitCode = 3
      return
    }
    passed = result.ok
  } else if (MODE === 'search') {
    const result = await watched(() => search(prep), OWN_LAG_MS)
    if (!result.reliable) {
      console.log('KẾT QUẢ search: KHÔNG HỢP LỆ (máy đo), không tính đạt hay không đạt')
      process.exitCode = 3
      return
    }
    passed = result.ok
  }
  else {
    const result = await watched(async () => ({ ok: await latency() }))
    passed = result.ok && result.reliable
  }
  console.log(`KẾT QUẢ ${MODE}: ${passed ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  if (!passed) process.exitCode = 1
})().catch((e) => {
  // Luồng phụ: ném tiếp để luồng chính nhận qua sự kiện error.
  if (!isMainThread) throw e
  console.error(`FAIL ${e.message}`)
  process.exitCode = 1
  disconnectAll()
  workers.forEach((worker) => worker.removeAllListeners('exit').terminate())
})
