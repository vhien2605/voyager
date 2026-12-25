// Đo tải M19 (TC-039, NFR-003). Node 22, không cần cài thêm gì.
//   api: 500 người nhắn riêng, trả lời, thu hồi tin của mình; mỗi người thao tác cách 3 đến 7 giây trong 60 giây; đạt khi mọi lời gọi
//        p95 ≤ 1 giây, lỗi < 1%, tin đã thu hồi không còn chữ trong database (TC-039).
//   latency: 10 cặp bạn, mỗi người 2 kết nối WebSocket, 200 tin lần lượt; đo từ lúc POST trả lời tới lúc người nhận có nội dung;
//            đạt khi p95 ≤ 2 giây, không thiếu tín hiệu, người ngoài không nhận gì (TC-010, NFR-005 a).
//   steady: 1000 người (500 cặp bạn), mỗi người 1 kết nối WebSocket, 1 triệu tin cũ; 50 tin riêng một giây, hai lượt, mỗi lượt
//           15 giây làm nóng rồi 60 giây đo; người nhận lấy tin (after hoặc size=1) và báo Đã xem như app. Đạt khi mọi lời gọi
//           p95 ≤ 1 giây, lỗi < 1%, tin và Đã xem tới nơi p95 ≤ 2 giây, không mất, không lặp, không lạc người, con trỏ đúng
//           (TC-031, TC-039, NFR-003, NFR-005 b; tin nhóm chưa có). Máy đo không giữ được nhịp hoặc trễ quá 100 ms thì
//           KHÔNG HỢP LỆ, mã thoát 3 (0 đạt, 1 không đạt, 2 gọi sai).
// Tuỳ chọn: TRIAL=yes chạy số nhỏ để thử script (không phải bằng chứng); API_LIMIT_MS chỉ cho phép siết ngưỡng 1000 ms,
// NOTIFY_LIMIT_MS chỉ cho phép siết ngưỡng 2000 ms. TRIAL_KC_URL, TRIAL_API_URL (chỉ cùng TRIAL=yes): máy chủ giả.
// Script tạo tài khoản, quan hệ bạn bè và tin giả thẳng vào database:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   COMMUNITY_DB_CONTAINER=<container postgres của community-service> node infra/load-chat.cjs <api|latency|steady>
const { randomUUID } = require('node:crypto')
const { readFileSync } = require('node:fs')
const { cpus, totalmem } = require('node:os')
const { sleep, sql, pool, tokens, call, accounts, measure, watched, openSocket, quantiles, p95 } = require('./load-lib.cjs')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER, LOADTEST_DISPOSABLE } = process.env
const MODE = process.argv[2]
const TRIAL = process.env.TRIAL === 'yes'
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !COMMUNITY_DB_CONTAINER || !['api', 'latency', 'steady'].includes(MODE)) {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER và chọn lệnh: api, latency, steady.')
  process.exit(2)
}
// latency: người i và i + PAIRS là một cặp. 200 tin chia 10 người gửi, dưới hạn 60 tin một phút (FR-005).
const PAIRS = TRIAL ? 3 : 10
const SAMPLES = TRIAL ? 12 : 200
// api: vòng bạn bè cần hơn 10 người.
const USERS = MODE === 'steady' ? (TRIAL ? 20 : 1000) : MODE === 'latency' ? PAIRS * 2 : TRIAL ? 20 : 500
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
// Đường dẫn các tin người i đã gửi và chưa thu hồi; số lần thu hồi thành công; số lần trích dẫn sai tin.
const own = Array.from({ length: USERS }, () => [])
let recalls = 0
// Tin đã thu hồi từ trước lượt đo: stack có thể vừa chạy ca khác.
let recalledBefore = 0
let wrongQuotes = 0

async function signIn() {
  await accounts(USERS, 'chat', async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
    ids[i] = me.data.userId
  })
}
const uuids = () => ids.map((id) => `'${id}'::uuid`).join(',')

// Tin cũ: hai người gửi xen kẽ, con trỏ của mỗi người ít nhất tới tin cuối của chính họ.
const oldMessages = (per) => `with fresh as (
         update conversations set last_seq = ${per}, last_message_at = now() - interval '1 minute'
         where last_seq = 0 returning id, direct_low, direct_high),
       old as (
         insert into messages (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at)
         select f.id, n, case when n % 2 = 0 then f.direct_low else f.direct_high end, gen_random_uuid(), 'TEXT',
           'tin cu so ' || n, now() - make_interval(mins => ${per + 1} - n)
         from fresh f, generate_series(1, ${per}) n)
       update conversation_members m set delivered_seq = ${per},
         read_seq = case when m.user_id = f.direct_low then ${per} else ${per - 1} end
       from fresh f where m.conversation_id = f.id;
       analyze;`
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
  community(oldMessages(OLD_MESSAGES))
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
  if (dice < 0.2) return ['POST gửi tin', 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai' }, [201]]
  if (dice < 0.27) return ['POST trả lời', 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai', replyToSeq: upTo(conversation.last) }, [201]]
  // Chưa có tin nào để thu hồi thì lần này lấy trang mới nhất.
  if (dice < 0.3 && own[i].length) return ['DELETE thu hồi', 'DELETE', own[i].splice(upTo(own[i].length) - 1, 1)[0], undefined, [204]]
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
  if (status === 204 && method === 'DELETE') recalls++
  if (status !== 201) return
  own[i].push(`${path}/${data.seq}`)
  if ((data.replyTo?.seq ?? null) !== (body.replyToSeq ?? null)) wrongQuotes++
  const id = path.split('/')[3]
  sent.push(`('${id}'::uuid, '${ids[i]}'::uuid, '${body.clientMessageId}'::uuid, ${Number(data.seq)}::bigint)`)
  saw(i, id, data.seq)
}

// Mỗi 201 có đúng một dòng mang đúng seq đã trả; mỗi cuộc trò chuyện có seq 1..n liền nhau và last_seq = n;
// số tin đã thu hồi bằng số lần thu hồi thành công, đúng những tin đó không còn chữ.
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
  const [allRecalled, uneven] = community(`select count(recalled_at), count(*) filter (where (recalled_at is null) = (body = '')) from messages;`).split('|').map(Number)
  const recalled = allRecalled - recalledBefore
  const ok = sent.length > 0 && wrong === 0 && broken === 0 && pointers === 0 && wrongQuotes === 0 && (TRIAL || recalls > 0) && recalled === recalls && uneven === 0
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} database: ${sent.length} câu trả lời 201, không đúng một dòng ${wrong}; ${conversations} cuộc trò chuyện, ${messages} tin, seq hở hoặc last_seq lệch ${broken}; thành viên có read_seq > delivered_seq hoặc delivered_seq > last_seq: ${pointers}`)
  console.log(`  trả lời kèm trích dẫn sai tin ${wrongQuotes}; ${recalls} lần thu hồi trả 204, ${recalled} tin bị thu hồi trong lượt đo theo database; tin đã thu hồi còn chữ hoặc tin thường mất chữ: ${uneven}`)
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

// ---- steady (TC-031, NFR-003, NFR-005 b) ----

const RATE = TRIAL ? 5 : 50
const WARMUP = TRIAL ? 3 : 15
const STEADY = TRIAL ? 10 : 60
const OLD_PER_PAIR = TRIAL ? 200 : 2000
// Máy đo chậm quá mức này (vòng lặp, hoặc gửi trễ nhịp) thì số đo không dùng được.
const OWN_LAG_MS = 100
// Báo đã xem sau khi có tin, như READ_DELAY của chatStore.
const READ_DELAY = 300
// Đo trên PostgreSQL 16 với migration hiện tại: dòng messages cùng hai chỉ mục, sau khi chèn.
const BYTES_PER_MESSAGE = 280
const RUN = `tai ${Date.now()}`
const freeMB = () => Number(/MemAvailable:\s+(\d+)/.exec(readFileSync('/proc/meminfo', 'utf8'))[1]) / 1024
const powerProfile = () => {
  try { return readFileSync('/sys/firmware/acpi/platform_profile', 'utf8').trim() } catch { return 'không đọc được' }
}

async function prepareSteady() {
  await signIn()
  const half = USERS / 2
  befriendPairs(half)
  const conversationOf = []
  await pool(half, 10, async (n) => {
    const { status, data } = await call(n, 'POST', '/api/conversations/direct', { userId: ids[n + half] })
    if (status !== 200) throw new Error(`mở cuộc trò chuyện lỗi ${status}`)
    conversationOf[n] = conversationOf[n + half] = data.id
  })
  const total = half * OLD_PER_PAIR
  console.log(`chèn ${total} tin cũ: cần khoảng ${Math.ceil((total * BYTES_PER_MESSAGE) / 1e6)} MB đĩa cho database, thêm tới 1 GB WAL`)
  const started = performance.now()
  community(oldMessages(OLD_PER_PAIR))
  const [old, size] = community(`select count(*), pg_database_size(current_database()) from messages
    where conversation_id in (${[...new Set(conversationOf)].map((id) => `'${id}'`).join(',')});`).split('|').map(Number)
  console.log(`  xong trong ${((performance.now() - started) / 1000).toFixed(0)} giây, database ${(size / 1e6).toFixed(0)} MB`)
  // Thiếu là chèn hỏng, thừa là stack này đã chạy steady: cả hai đều làm sai số seq mà máy đo giả định.
  if (old !== total) throw new Error(`có ${old} tin trong các cuộc trò chuyện, cần đúng ${total} tin cũ: cần stack mới`)
  return conversationOf
}

async function steady(conversationOf) {
  const half = USERS / 2
  const peer = (u) => (u + half) % USERS
  // Chỗ chọn người gửi và cuộc trò chuyện cho tin thứ n: quay vòng, nên không ai tới 60 tin một phút (FR-005).
  const pick = (n) => ({ from: n % USERS, to: peer(n % USERS), id: conversationOf[n % USERS] })

  const known = Array(USERS).fill(OLD_PER_PAIR)
  const asked = Array.from({ length: USERS }, () => new Set())
  // Những lần PUT read được trả 204 và những Đã xem tới nơi, theo người.
  const reads = Array.from({ length: USERS }, () => [])
  const receipts = Array.from({ length: USERS }, () => [])
  const byText = new Map()
  // Mọi tin đã được báo tới từng người; client tự lấy bù được tin mất tín hiệu nên phải đếm riêng.
  const signalled = Array.from({ length: USERS }, () => new Set())
  const doubled = new Set()
  let strangers = 0
  let repeated = 0
  let lost = 0
  let fetches = 0
  let measureFrom = Infinity
  let calls = {}
  // Những lượt lấy tin và báo đã xem còn dở.
  const busy = new Set()
  // Đã xem tới muộn quá nửa khoảng giữa hai lần đọc của một người là của tin sau: tín hiệu của tin này đã mất.
  const LOST_MS = ((USERS / RATE) * 1000) / 2

  // Mọi lời gọi bắt đầu sau phần làm nóng đều được tính.
  async function timed(name, expected, user, method, path, body) {
    const counted = performance.now() >= measureFrom
    const into = calls
    const answer = await call(user, method, path, body)
    if (counted) {
      const row = (into[name] ??= { times: [], bad: {} })
      row.times.push(answer.ms)
      if (answer.status !== expected) row.bad[answer.status] = (row.bad[answer.status] ?? 0) + 1
    }
    return answer
  }

  // Tab của người u, đang mở cuộc trò chuyện của họ và đứng ở cuối.
  async function heard(u, seq) {
    if (seq <= known[u]) return
    if (asked[u].has(seq)) return void repeated++
    asked[u].add(seq)
    const path = `/api/conversations/${conversationOf[u]}`
    const newest = fetches++ % 2 === 1
    const { status, data } = await timed(newest ? 'GET size=1' : 'GET after', 200, u, 'GET', `${path}/messages?${newest ? 'size=1' : `after=${known[u]}`}`)
    if (status !== 200) return void asked[u].delete(seq)
    const at = performance.now()
    let top = 0
    for (const item of data.items) {
      known[u] = Math.max(known[u], item.seq)
      if (item.senderId === ids[u]) continue
      top = Math.max(top, item.seq)
      const message = byText.get(item.text)
      if (!message) continue
      if (message.textSeq === undefined) Object.assign(message, { textSeq: item.seq, textAt: at })
      else if (message.textSeq !== item.seq) doubled.add(item.text)
    }
    if (!top) return
    await sleep(READ_DELAY)
    const put = await timed('PUT đã xem', 204, u, 'PUT', `${path}/read`, { seq: top })
    if (put.status === 204) reads[u].push({ seq: top, at: performance.now() })
  }

  const connectStart = performance.now()
  await pool(USERS, 50, async (u) => {
    // Vé sống 30 giây, nên xin xong là mở ngay.
    const { status, data } = await call(u, 'POST', '/api/notifications/ws-tickets')
    if (status !== 201) throw new Error(`xin vé ${status}`)
    const { socket, opened } = openSocket(data.ticket, {
      message({ type, data }, at) {
        if (!type.startsWith('chat.')) return
        if (data.conversationId !== conversationOf[u]) return void strangers++
        if (type === 'chat.message') {
          signalled[u].add(data.seq)
          const work = heard(u, data.seq).finally(() => busy.delete(work))
          busy.add(work)
        }
        if (type === 'chat.receipts') {
          for (const it of data.receipts) if (it.userId === ids[peer(u)]) receipts[u].push({ seq: it.readSeq, at })
        }
      },
      close() { if (!stopping) lost++ },
    })
    sockets.push(socket)
    await opened
  })
  console.log(`mở ${USERS} kết nối trong ${((performance.now() - connectStart) / 1000).toFixed(1)} giây`)
  await sleep(1000)

  const readAt = (m) => reads[m.to].find((it) => it.seq >= m.seq)?.at
  const receiptAt = (m) => receipts[m.from].find((it) => it.seq >= m.seq)?.at
  const arrived = (m) => m.textAt !== undefined && receiptAt(m) !== undefined

  let lowest = freeMB()
  const memory = setInterval(() => (lowest = Math.min(lowest, freeMB())), 1000)
  const sentAt = Array.from({ length: USERS }, () => [])
  let passed = true
  let valid = true
  let n = 0

  async function send(message, at) {
    const clientMessageId = randomUUID()
    sentAt[message.from].push(at)
    const { status, data } = await timed('POST gửi tin', 201, message.from, 'POST', `/api/conversations/${message.id}/messages`, { clientMessageId, text: message.text })
    if (status !== 201) return
    message.answered = performance.now()
    message.seq = data.seq
    known[message.from] = Math.max(known[message.from], data.seq)
    sent.push(`('${message.id}'::uuid, '${ids[message.from]}'::uuid, '${clientMessageId}'::uuid, ${Number(data.seq)}::bigint)`)
  }

  for (const round of [1, 2]) {
    calls = {}
    const messages = []
    const posts = []
    const late = []
    const start = performance.now()
    measureFrom = start + WARMUP * 1000
    let first
    let last
    for (let k = 0; k < (WARMUP + STEADY) * RATE; k++) {
      const due = start + (k * 1000) / RATE
      const wait = due - performance.now()
      if (wait > 0) await sleep(wait)
      const at = performance.now()
      const message = { ...pick(n), text: `${RUN} ${n}`, counted: k >= WARMUP * RATE }
      n++
      if (message.counted) {
        first ??= at
        last = at
        late.push(at - due)
      }
      byText.set(message.text, message)
      messages.push(message)
      posts.push(send(message, at))
    }
    await Promise.all(posts)
    const stored201 = messages.filter((m) => m.seq !== undefined)
    for (const end = Date.now() + 10_000; Date.now() < end && !stored201.every(arrived); ) await sleep(50)
    // Chờ thêm để tín hiệu lặp hoặc đi lạc kịp tới.
    await sleep(2000)
    // Lời gọi còn dở (call bỏ sau 15 giây) cũng phải vào p95 và tỷ lệ lỗi của lượt; chờ thêm cho Đã xem của nó kịp tới.
    while (busy.size) {
      await Promise.all(busy)
      await sleep(2000)
    }

    const rate = (late.length - 1) / ((last - first) / 1000)
    const kept = rate >= RATE * 0.99 && p95(late) <= OWN_LAG_MS
    valid &&= kept
    console.log(`lượt ${round}: nhịp gửi đạt ${rate.toFixed(1)}/${RATE} tin mỗi giây trong ${STEADY} giây, gửi trễ nhịp p95=${p95(late).toFixed(0)}ms max=${Math.max(...late).toFixed(0)}ms${kept ? '' : ' — MÁY ĐO KHÔNG GIỮ ĐƯỢC NHỊP'}`)
    for (const name of ['POST gửi tin', 'GET after', 'GET size=1', 'PUT đã xem']) {
      const { times, bad } = calls[name] ?? { times: [], bad: {} }
      const errors = Object.values(bad).reduce((a, b) => a + b, 0) / times.length
      const ok = times.length > 0 && p95(times) <= LIMIT_MS && errors < 0.01
      passed &&= ok
      console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${name}: n=${times.length} ${quantiles(times)} lỗi=${(errors * 100).toFixed(2)}% ${JSON.stringify(bad)} (ngưỡng p95 ≤ ${LIMIT_MS}ms, lỗi < 1%)`)
    }
    const measured = stored201.filter((m) => m.counted)
    const arrivals = [
      ['từ lúc POST trả lời tới lúc người nhận có nội dung', measured.filter((m) => m.textAt !== undefined).map((m) => m.textAt - m.answered)],
      ['từ lúc PUT read trả lời tới lúc người gửi có Đã xem', measured.filter((m) => readAt(m) !== undefined && receiptAt(m) !== undefined).map((m) => receiptAt(m) - readAt(m))],
    ]
    for (const [label, times] of arrivals) {
      const ok = times.length > 0 && p95(times) <= NOTIFY_LIMIT_MS
      passed &&= ok
      console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${label}: n=${times.length} ${quantiles(times)} (ngưỡng p95 ≤ ${NOTIFY_LIMIT_MS}ms)`)
    }
    const noText = stored201.filter((m) => m.textAt === undefined).length
    const noReceipt = stored201.filter((m) => readAt(m) !== undefined && !(receiptAt(m) - readAt(m) <= LOST_MS)).length
    const noSignal = stored201.filter((m) => !signalled[m.to].has(m.seq)).length
    const all = noSignal === 0 && noText === 0 && noReceipt === 0
    passed &&= all
    console.log(`  ${all ? 'ĐẠT ' : 'KHÔNG ĐẠT'} ${stored201.length}/${messages.length} tin được lưu (kể cả làm nóng): người nhận không có tín hiệu ${noSignal}, không có nội dung ${noText}, người gửi mất Đã xem (không tới, hoặc tới sau PUT read trả lời quá ${LOST_MS / 1000} giây) ${noReceipt}`)
  }
  clearInterval(memory)
  disconnectAll()

  // Số tin nhiều nhất một tài khoản gửi trong 60 giây bất kỳ.
  const perMinute = Math.max(...sentAt.map((times) => Math.max(0, ...times.map((from, i) => times.filter((t, j) => j >= i && t - from < 60_000).length))))
  valid &&= perMinute <= 60
  const machine = `RAM còn trống thấp nhất ${lowest.toFixed(0)} MB trên ${(totalmem() / 2 ** 20).toFixed(0)} MB, ${cpus().length} CPU; máy đo dùng ${(process.memoryUsage().rss / 2 ** 20).toFixed(0)} MB; chế độ nguồn ${powerProfile()}`
  // Đối chiếu database gọi psql đồng bộ, chặn vòng lặp: chạy sau khi đã thôi đo trễ của máy đo.
  const verify = () => {
    const twice = Number(community(`select count(*) from (select 1 from messages where body like '${RUN} %' group by conversation_id, body having count(*) > 1) t;`))
    const top = conversationOf.flatMap((id, u) => (reads[u].length ? [`('${id}'::uuid, '${ids[u]}'::uuid, ${Math.max(...reads[u].map((it) => it.seq))}::bigint)`] : []))
    const behind = top.length
      ? Number(community(`select count(*) from (values ${top.join(',')}) t (c, u, n)
          left join conversation_members m on m.conversation_id = t.c and m.user_id = t.u where m.read_seq is null or m.read_seq < t.n;`))
      : 0
    const clean = doubled.size === 0 && twice === 0 && strangers === 0 && lost === 0 && behind === 0
    console.log(`  ${clean ? 'ĐẠT ' : 'KHÔNG ĐẠT'} tin lặp: ở người nhận ${doubled.size}, trong database ${twice}; tín hiệu tới sai người ${strangers}; kết nối bị mất ${lost}/${USERS}; con trỏ đã xem thấp hơn số đã được trả 204: ${behind}; tín hiệu chat.message lặp (được phép) ${repeated}`)
    const database = stored()
    console.log(`  một tài khoản gửi nhiều nhất ${perMinute} tin trong 60 giây (hạn 60); ${machine}`)
    return passed && clean && database
  }
  return { verify, valid }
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
  let conversationOf
  if (MODE === 'steady') conversationOf = await prepareSteady()
  else await (MODE === 'api' ? prepare() : signIn())
  recalledBefore = Number(community('select count(recalled_at) from messages;'))
  console.log(`chuẩn bị mất ${((performance.now() - started) / 1000).toFixed(0)} giây`)
  let passed
  if (MODE === 'steady') {
    const result = await watched(() => steady(conversationOf), OWN_LAG_MS)
    const ok = result.verify()
    if (!result.valid || !result.reliable) {
      console.log('KẾT QUẢ steady: KHÔNG HỢP LỆ (máy đo), không tính đạt hay không đạt')
      process.exitCode = 3
      return
    }
    passed = ok
  } else if (MODE === 'api') passed = await api()
  else {
    const result = await watched(async () => ({ ok: await latency() }))
    passed = result.ok && result.reliable
  }
  console.log(`KẾT QUẢ ${MODE}: ${passed ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  if (!passed) process.exitCode = 1
})().catch((e) => { console.error(`FAIL ${e.message}`); process.exitCode = 1; disconnectAll() })
