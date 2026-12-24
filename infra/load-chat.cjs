// Đo tải M19 (TC-039, NFR-003). Node 22, không cần cài thêm gì.
//   api: 500 người nhắn riêng, mỗi người thao tác cách 3 đến 7 giây trong 60 giây; đạt khi mọi lời gọi p95 ≤ 1 giây, lỗi < 1%.
// Tuỳ chọn: TRIAL=yes chạy số nhỏ để thử script (không phải bằng chứng); API_LIMIT_MS chỉ cho phép siết ngưỡng 1000 ms.
// Script tạo tài khoản, quan hệ bạn bè và tin giả thẳng vào database:
// CHỈ chạy trên stack dùng xong bỏ (compose project riêng, xong thì `docker compose down -v`).
//   LOADTEST_DISPOSABLE=yes ADMIN_PASSWORD=<mật khẩu admin Keycloak> \
//   USER_DB_CONTAINER=<container postgres của user-service> \
//   COMMUNITY_DB_CONTAINER=<container postgres của community-service> node infra/load-chat.cjs api
const { randomUUID } = require('node:crypto')
const { sql, pool, tokens, call, accounts, measure, watched } = require('./load-lib.cjs')
const { ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER, LOADTEST_DISPOSABLE } = process.env
const MODE = process.argv[2]
const TRIAL = process.env.TRIAL === 'yes'
if (LOADTEST_DISPOSABLE !== 'yes' || !ADMIN_PASSWORD || !USER_DB_CONTAINER || !COMMUNITY_DB_CONTAINER || MODE !== 'api') {
  console.error('Đặt LOADTEST_DISPOSABLE=yes, ADMIN_PASSWORD, USER_DB_CONTAINER, COMMUNITY_DB_CONTAINER và chọn lệnh: api.')
  process.exit(2)
}
// Vòng bạn bè cần hơn 10 người.
const USERS = TRIAL ? 20 : 500
const SECONDS = TRIAL ? 20 : 60
const OLD_MESSAGES = 200
const LIMIT_MS = Math.min(Number(process.env.API_LIMIT_MS ?? 1000), 1000)
const community = (text) => sql(text, COMMUNITY_DB_CONTAINER, 'voyager_community')
const any = (list) => list[Math.floor(Math.random() * list.length)]
const upTo = (n) => 1 + Math.floor(Math.random() * n)

const ids = []
// Cuộc trò chuyện của từng người: { id, other, last }; mỗi thành viên một bản riêng, last là số cuối chính họ biết.
const mine = Array.from({ length: USERS }, () => [])
// Mọi câu trả lời 201, để đối chiếu với database.
const sent = []

async function prepare() {
  await accounts(USERS, 'chat', async (i) => {
    const me = await call(i, 'GET', '/api/users/me')
    if (me.status !== 200) throw new Error(`hồ sơ người ${i} lỗi ${me.status}`)
    ids[i] = me.data.userId
  })
  // Vòng tròn: ai cũng là bạn của năm người kế tiếp.
  sql(`with p as (select a, row_number() over () - 1 as i from unnest(array[${ids.map((id) => `'${id}'::uuid`).join(',')}]) a)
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
  const conversation = any(mine[i])
  const path = `/api/conversations/${conversation.id}`
  const dice = Math.random()
  if (dice < 0.35) return ['POST gửi tin', 'POST', `${path}/messages`, { clientMessageId: randomUUID(), text: 'tin do tai' }, [201]]
  if (dice < 0.65) return ['GET trang mới nhất', 'GET', `${path}/messages`, undefined, [200]]
  if (dice < 0.75) return ['GET trang before', 'GET', `${path}/messages?before=${1 + upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.8) return ['GET trang around', 'GET', `${path}/messages?around=${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.85) return ['GET một tin', 'GET', `${path}/messages/${upTo(conversation.last)}`, undefined, [200]]
  if (dice < 0.95) return ['GET cuộc trò chuyện', 'GET', path, undefined, [200]]
  return ['POST mở lại tin riêng', 'POST', '/api/conversations/direct', { userId: conversation.other }, [200]]
}

function done(i, { path, body, status, data }) {
  if (status !== 201) return
  const id = path.split('/')[3]
  sent.push(`('${id}'::uuid, '${ids[i]}'::uuid, '${body.clientMessageId}'::uuid, ${Number(data.seq)}::bigint)`)
  const conversation = mine[i].find((it) => it.id === id)
  conversation.last = Math.max(conversation.last, data.seq)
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
  const ok = sent.length > 0 && wrong === 0 && broken === 0
  console.log(`  ${ok ? 'ĐẠT ' : 'KHÔNG ĐẠT'} database: ${sent.length} câu trả lời 201, không đúng một dòng ${wrong}; ${conversations} cuộc trò chuyện, ${messages} tin, seq hở hoặc last_seq lệch ${broken}`)
  return ok
}

;(async () => {
  if (TRIAL) console.log('CHẠY THỬ với số nhỏ: không phải bằng chứng')
  const started = performance.now()
  await prepare()
  console.log(`chuẩn bị mất ${((performance.now() - started) / 1000).toFixed(0)} giây`)
  const load = await watched(async () => ({
    ok: await measure(`${USERS} người, nghỉ 3-7 giây, ${SECONDS} giây (ngưỡng p95 ≤ ${LIMIT_MS}ms)`, SECONDS, { active: USERS, nextAction, done, limitMs: LIMIT_MS }),
  }))
  const passed = stored() && load.ok && load.reliable
  console.log(`KẾT QUẢ ${MODE}: ${passed ? 'ĐẠT' : 'KHÔNG ĐẠT'}`)
  if (!passed) process.exitCode = 1
})().catch((e) => { console.error(`FAIL ${e.message}`); process.exitCode = 1 })
