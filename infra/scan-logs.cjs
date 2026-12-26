// Quét log tìm dữ liệu không được lộ (TC-024, NFR-006). Chỉ in số lần và loại, không in giá trị.
//   SCAN_VALUES=<file "loại<TAB>giá trị" do load-social.cjs ghi> node infra/scan-logs.cjs <file log>...
//   File log gồm cả của messaging-service và recommend-service. RABBITMQ_API đọc mọi hàng đợi, kể cả *.dlq và recommend.*.
//   CDN_CONTAINER=<container cdn> đọc thêm log của CDN bằng docker logs; log đó còn không được có query string nào.
//   SCAN_VALUES cũng do load-chat.cjs ghi (từ khoá, tên nhóm, tên file, nội dung tin).
// Tìm đúng các giá trị trong SCAN_VALUES và các biến môi trường *PASSWORD*, *SECRET*, cùng các mẫu:
// JWT, địa chỉ email, tham số ticket=, q= và chữ ký s= trên URL.
// Mỗi giá trị được tìm cả dạng mã hoá trên đường dẫn (%20 hoặc +), dạng thoát trong JSON (\uXXXX) và dạng bỏ dấu chữ thường
// như chỉ mục tìm giữ.
//   M18 (TC-024): load-feed.cjs và outage-feed.cjs ghi vào SCAN_VALUES chữ bài, hashtag, từ khoá, sở thích đánh dấu.
//   SCAN_COMMUNITY_DB_CONTAINER, SCAN_USER_DB_CONTAINER: database của service khác với nơi giữ dữ liệu chỉ được không có loại đó
//   (community không có từ khoá, sở thích; user không có chữ bài, hashtag).
//   M17 (TC-037), tuỳ chọn thêm nguồn:
//   RABBITMQ_API=http://localhost:15672 RABBITMQ_PASSWORD=<mật khẩu> [RABBITMQ_USER=voyager] đọc message đang nằm trong mọi
//   hàng đợi (lấy ra rồi trả lại; chỉ trên stack dùng xong bỏ).
//   SCAN_DB_CONTAINER=<postgres của notification-service> đọc mọi bảng bằng pg_dump.
const { spawnSync } = require('node:child_process')
const { readFileSync } = require('node:fs')
const files = process.argv.slice(2)
const { CDN_CONTAINER, RABBITMQ_API, RABBITMQ_USER = 'voyager', RABBITMQ_PASSWORD, SCAN_DB_CONTAINER, SCAN_COMMUNITY_DB_CONTAINER, SCAN_USER_DB_CONTAINER } = process.env
if (!files.length && !CDN_CONTAINER && !RABBITMQ_API && !SCAN_DB_CONTAINER && !SCAN_COMMUNITY_DB_CONTAINER && !SCAN_USER_DB_CONTAINER) {
  console.error('Thiếu file log.')
  process.exit(2)
}
const values = new Map()
if (process.env.SCAN_VALUES) {
  for (const line of readFileSync(process.env.SCAN_VALUES, 'utf8').split('\n').filter(Boolean)) {
    const [kind, value] = line.split('\t')
    values.set(value, kind)
  }
}
for (const [name, value] of Object.entries(process.env)) {
  if (/PASSWORD|SECRET/.test(name) && value.length >= 8) values.set(value, 'secret')
}
const known = {}
for (const kind of values.values()) known[kind] = (known[kind] ?? 0) + 1
console.log(`giá trị cần tìm: ${JSON.stringify(known)}`)
const PATTERNS = {
  'mẫu JWT': /eyJ[\w-]{10,}\.[\w-]{10,}\.[\w-]*/g,
  'mẫu email': /[\w.+-]+@[\w-]+\.[a-z]{2,}/gi,
  'mẫu ticket=': /[?&]ticket=[\w%-]+/g,
  'mẫu q=': /[?&]q=[^\s&"]+/g,
  'chữ ký s=': /[?&]s=[0-9a-f]{16,}/gi,
}
// Access log của CDN chỉ ghi đường dẫn: dấu ? kèm tham số ở đâu cũng là lộ (kể cả dòng lỗi của Nginx).
const CDN_PATTERNS = { 'query string': /\?[^\s"?]*=/g }
const logs = files.map((file) => ({ name: file.split('/').pop(), text: readFileSync(file, 'utf8'), patterns: PATTERNS }))
if (CDN_CONTAINER) {
  const run = spawnSync('docker', ['logs', CDN_CONTAINER], { encoding: 'utf8', maxBuffer: 256 * 2 ** 20 })
  if (run.status !== 0) {
    console.error(`Không đọc được log của container ${CDN_CONTAINER}.`)
    process.exit(2)
  }
  logs.push({ name: 'cdn (docker logs)', text: run.stdout + run.stderr, patterns: { ...PATTERNS, ...CDN_PATTERNS } })
}
function dump(container, db) {
  const run = spawnSync('docker', ['exec', container, 'pg_dump', '-U', 'voyager', '-d', db, '--data-only'], { encoding: 'utf8', maxBuffer: 2 ** 29 })
  if (run.status !== 0) {
    console.error(`Không đọc được database của container ${container}.`)
    process.exit(2)
  }
  return run.stdout
}
if (SCAN_DB_CONTAINER) logs.push({ name: 'bảng của notification-service', text: dump(SCAN_DB_CONTAINER, 'voyager_notification'), patterns: PATTERNS })
// Database có giữ dữ liệu riêng của chính nó (email, chữ bài…) nên chỉ tìm đúng các loại không được có ở đó.
if (SCAN_COMMUNITY_DB_CONTAINER) logs.push({ name: 'bảng của community-service', text: dump(SCAN_COMMUNITY_DB_CONTAINER, 'voyager_community'), patterns: {}, kinds: ['từ khoá', 'sở thích'] })
if (SCAN_USER_DB_CONTAINER) logs.push({ name: 'bảng của user-service', text: dump(SCAN_USER_DB_CONTAINER, 'voyager_user'), patterns: {}, kinds: ['chữ của bài', 'hashtag'] })

// Message đang chờ trong RabbitMQ, qua management API; ack_requeue_true trả lại hàng đợi.
async function waiting() {
  const api = async (path, body) => {
    const r = await fetch(`${RABBITMQ_API}/api${path}`, {
      method: body ? 'POST' : 'GET',
      headers: { Authorization: `Basic ${Buffer.from(`${RABBITMQ_USER}:${RABBITMQ_PASSWORD}`).toString('base64')}`, 'Content-Type': 'application/json' },
      body: body && JSON.stringify(body),
    })
    if (!r.ok) throw new Error(`RabbitMQ ${path}: ${r.status}`)
    return r.json()
  }
  const lines = []
  const queues = await api('/queues')
  for (const { name, vhost } of queues) {
    const messages = await api(`/queues/${encodeURIComponent(vhost)}/${encodeURIComponent(name)}/get`, { count: 100000, ackmode: 'ack_requeue_true', encoding: 'auto' })
    for (const { payload, payload_encoding, routing_key, properties } of messages) {
      lines.push(`${name} ${routing_key} ${JSON.stringify(properties)} ${payload_encoding === 'base64' ? Buffer.from(payload, 'base64').toString('utf8') : payload}`)
    }
  }
  console.log(`RabbitMQ: ${queues.length} hàng đợi, ${lines.length} message đang chờ`)
  return lines.map((line) => `${line}\n`).join('')
}

// Các dạng một giá trị có thể nằm trong log.
function forms(value) {
  const url = encodeURIComponent(value)
  const lower = url.replace(/%[0-9A-F]{2}/g, (hex) => hex.toLowerCase())
  const json = JSON.stringify(value).slice(1, -1)
  const ascii = (digits) => json.replace(/[\u007f-\uffff]/g, (c) => `\\u${digits(c.charCodeAt(0).toString(16).padStart(4, '0'))}`)
  const folded = value.normalize('NFD').replace(/\p{M}/gu, '').replaceAll('Đ', 'D').replaceAll('đ', 'd').toLowerCase()
  return new Set([value, folded, url, url.replaceAll('%20', '+'), lower, lower.replaceAll('%20', '+'), json, ascii((hex) => hex), ascii((hex) => hex.toUpperCase())])
}

let total = 0
let empty = false
function scan({ name, text, patterns, kinds }) {
  // CDN chưa phục vụ gì thì không có gì để quét: không tính là đạt.
  if (patterns !== PATTERNS && !kinds && !text.trim()) empty = true
  const found = {}
  for (const [value, kind] of values) {
    if (kinds && !kinds.includes(kind)) continue
    let n = 0
    for (const form of forms(value)) n += text.split(form).length - 1
    if (n) found[kind] = (found[kind] ?? 0) + n
  }
  for (const [kind, pattern] of Object.entries(patterns)) {
    const n = text.match(pattern)?.length ?? 0
    if (n) found[kind] = n
  }
  total += Object.values(found).reduce((a, b) => a + b, 0)
  console.log(`${name}: ${text.split('\n').length - 1} dòng, tìm thấy ${JSON.stringify(found)}`)
}

;(async () => {
  if (RABBITMQ_API) logs.push({ name: 'message trong RabbitMQ', text: await waiting(), patterns: PATTERNS })
  logs.forEach(scan)
  if (empty) console.log('KHÔNG ĐẠT: log của CDN trống, chưa quét được gì')
  console.log(total ? `KHÔNG ĐẠT: ${total} lần xuất hiện` : empty ? 'KHÔNG ĐẠT' : 'ĐẠT: 0 lần xuất hiện')
  process.exitCode = total || empty ? 1 : 0
})().catch((e) => {
  console.error(e.message)
  process.exit(2)
})
