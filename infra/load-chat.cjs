// Đo tải M19 (TC-039, NFR-003). Node 22, không cần cài thêm gì.
//   api: 500 người nhắn riêng, mỗi người thao tác cách 3 đến 7 giây trong 60 giây; đạt khi mọi lời gọi p95 ≤ 1 giây, lỗi < 1% (TC-039).
//   latency: 10 cặp bạn, mỗi người 2 kết nối WebSocket, 200 tin lần lượt; đo từ lúc POST trả lời tới lúc người nhận có nội dung;
//            đạt khi p95 ≤ 2 giây, không thiếu tín hiệu, người ngoài không nhận gì (TC-010, NFR-005 a).
// Tuỳ chọn: TRIAL=yes chạy số nhỏ để thử script (không phải bằng chứng); API_LIMIT_MS chỉ cho phép siết ngưỡng 1000 ms,
// NOTIFY_LIMIT_MS chỉ cho phép siết ngưỡng 2000 ms.
// Script tạo tài khoản, quan hệ bạn bè và tin giả thẳng vào database:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   COMMUNITY_DB_CONTAINER=<container postgres của community-service> node infra/load-chat.cjs <api|latency>
const { randomUUID } = require('node:crypto')
const { sleep, sql, pool, tokens, call, accounts, measure, watched, openSocket, quantiles, p95 } = require('./load-lib.cjs')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER, LOADTEST_DISPOSABLE } = process.env
const MODE = process.argv[2]
const TRIAL = process.env.TRIAL === 'yes'
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !COMMUNITY_DB_CONTAINER || !['api', 'latency'].includes(MODE)) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER và chọn lệnh: api, latency.')
  process.exit(2)
}
// latency: người i và i + PAIRS là một cặp. 200 tin chia 10 người gửi, dưới hạn 60 tin một phút (FR-005).
const PAIRS = TRIAL ? 3 : 10
const SAMPLES = TRIAL ? 12 : 200
// api: vòng bạn bè cần hơn 10 người.
const USERS = MODE === 'latency' ? PAIRS * 2 : TRIAL ? 20 : 500
const SECONDS = TRIAL ? 20 : 60
const OLD_MESSAGES = 200
const LIMIT_MS = Math.min(Number(process.env.API_LIMIT_MS ?? 1000), 1000)
const NOTIFY_LIMIT_MS = Math.min(Number(process.env.NOTIFY_LIMIT_MS ?? 2000), 2000)
const community = (text) => sql(text, COMMUNITY_DB_CONTAINER, 'voyager_community')
const any = (list) => list[Math.floor(Math.random() * list.length)]
const upTo = (n) => 1 + Math.floor(Math.random() * n)

const ids = []
// Cuộc trò chuyện của từng người: { id, other, last }; mỗi thành viên một bản riêng, last là số cuối chính họ biết.
const mine = Array.from({ length: USERS }, () => [])
// Trang sau của danh sách mà từng người đang cầm.
const cursors = []
// Mọi câu trả lời 201, để đối chiếu với database.
const sent = []

async function signIn() {
  await accounts(USERS, 'chat', async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
    ids[i] = me.data.userId
  })
}
const uuids = () => ids.map((id) => `'${id}'::uuid`).join(',')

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
  // Tin cũ: hai người gửi xen kẽ, con trỏ của mỗi người ít nhất tới tin cuối của chính họ.
  community(`with fresh as (
         update conversations set last_seq = ${OLD_MESSAGES}, last_message_at = now() - interval '1 minute'
         where last_seq = 0 returning id, direct_low, direct_high),
       old as (
         insert into messages (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at)
         select f.id, n, case when n % 2 = 0 then f.direct_low else f.direct_high end, gen_random_uuid(), 'TEXT',
           'tin cu so ' || n, now() - make_interval(mins => ${OLD_MESSAGES + 1} - n)
         from fresh f, generate_series(1, ${OLD_MESSAGES}) n)
       update conversation_members m set delivered_seq = ${OLD_MESSAGES},
         read_seq = case when m.user_id = f.direct_low then ${OLD_MESSAGES} else ${OLD_MESSAGES - 1} end
       from fresh f where m.conversation_id = f.id;
       analyze;`)
  console.log(`chuẩn bị: ${USERS} người đăng nhập, ${community('select count(*) from conversations')} cuộc trò chuyện, ${community('select count(*) from messages')} tin cũ`)
}

// Mỗi thao tác trả [tên, method, path, body, các mã coi là đúng].
function nextAction(i) {
  // Vừa nhận một trang còn nữa thì lần thao tác kế cuộn xuống lấy trang sau.
  const cursor = cursors[i]
  if (cursor) {
    cursors[i] = undefined
    return ['GET danh sách trang sau', 'GET', `/api/conversations?size=2&cursor=${encodeURIComponent(cursor)}`, undefined, [200]]
  }
  const conversation = any(mine[i])
  const path = `/api/conversations/${conversation.id}`
  const dice = Math.random()
  if (dice < 0.3) return ['POST gửi tin', 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai' }, [201]]
  if (dice < 0.52) return ['GET trang mới nhất', 'GET', `${path}/messages`, undefined, [200]]
  if (dice < 0.59) return ['GET trang before', 'GET', `${path}/messages?before=${1 + upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.63) return ['GET trang around', 'GET', `${path}/messages?around=${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.67) return ['GET một tin', 'GET', `${path}/messages/${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.74) return ['GET cuộc trò chuyện', 'GET', path, undefined, [200]]
  if (dice < 0.78) return ['POST mở lại tin riêng', 'POST', '/api/conversations/direct', { userId: conversation.other }, [200]]
  // Mỗi người chỉ có 4 cuộc trò chuyện, dưới cỡ trang 20: thỉnh thoảng xin trang 2 để có trang sau.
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

function done(i, { method, path, body, status, data }) {
  if (status === 200 && method === 'GET' && data) {
    if (data.nextCursor) cursors[i] = data.nextCursor
    if (data.nextCursor !== undefined) data.items.forEach((it) => saw(i, it.id, it.lastMessage.seq))
    else if (data.lastSeq !== undefined) saw(i, path.split(/[/?]/)[3], data.lastSeq)
  }
  if (status !== 201) return
  const id = path.split('/')[3]
  sent.push(`('${id}'::uuid, '${ids[i]}'::uuid, '${body.clientMessageId}'::uuid, ${Number(data.seq)}::bigint)`)
  saw(i, id, data.seq)
}

// Mỗi 201 có đúng một dòng mang đúng seq đã trả; mỗi cuộc trò chuyện có seq 1..n liền nhau và last_seq = n.
function stored() {
  const wrong = sent.length
    ? Number(community(`select count(*) from (values ${sent.join(',')}) t (c, s, k, n)
        where array(select m.seq::bigint from messages m where m.conversation_id = t.c and m.sender_id = t.s and m.client_message_id = t.k) <> array[t.n];`))
    : 0
  const [conversations, messages, broken] = community(`select count(*), coalesce(sum(m.n), 0),
      count(*) filter (where c.last_seq <> coalesce(m.n, 0) or c.last_seq <> coalesce(m.high, 0) or coalesce(m.low, 1) <> 1)
    from conversations c left join (select conversation_id, count(*) n, min(seq) low, max(seq) high from messages group by 1) m
      on m.conversation_id = c.id;`).split('|').map(Number)
  const pointers = Number(community(`select count(*) from conversation_members m join conversations c on c.id = m.conversation_id
    where m.read_seq > m.delivered_seq or m.delivered_seq > c.last_seq;`))
  const ok = sent.length > 0 && wrong === 0 && broken === 0 && pointers === 0
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} database: ${sent.length} câu trả lời 201, không đúng một dòng ${wrong}; ${conversations} cuộc trò chuyện, ${messages} tin, seq hở hoặc last_seq lệch ${broken}; thành viên có read_seq > delivered_seq hoặc delivered_seq > last_seq: ${pointers}`)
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
  sql(`with p as (select a, row_number() over () - 1 as i from unnest(array[${uuids()}]) a)
       insert into friendships (user_low, user_high, status, requested_by, request_id, created_at, accepted_at)
       select least(p.a, q.a), greatest(p.a, q.a), 'ACCEPTED', p.a, gen_random_uuid(), now(), now()
       from p join p q on q.i = p.i + ${PAIRS}
       on conflict do nothing;`)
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

async function api() {
  const load = await watched(async () => ({
    ok: await measure(`${USERS} người, nghỉ 3-7 giây, ${SECONDS} giây (ngưỡng p95 ≤ ${LIMIT_MS}ms)`, SECONDS, { active: USERS, nextAction, done, limitMs: LIMIT_MS }),
  }))
  return stored() && load.ok && load.reliable
}

;(async () => {
  if (TRIAL) console.log('CHẠY THỬ với số nhỏ: không phải bằng chứng')
  const started = performance.now()
  await (MODE === 'api' ? prepare() : signIn())
  console.log(`chuẩn bị mất ${((performance.now() - started) / 1000).toFixed(0)} giây`)
  let passed
  if (MODE === 'api') passed = await api()
  else {
    const result = await watched(async () => ({ ok: await latency() }))
    passed = result.ok && result.reliable
  }
  console.log(`KẾT QUẢ ${MODE}: ${passed ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  if (!passed) process.exitCode = 1
})().catch((e) => { console.error(`FAIL ${e.message}`); process.exitCode = 1; disconnectAll() })
