// Quét log tìm dữ liệu không được lộ (TC-024, NFR-006). Chỉ in số lần và loại, không in giá trị.
//   SCAN_VALUES=<file "loại<TAB>giá trị" do load-social.cjs ghi> node infra/scan-logs.cjs <file log>...
//   CDN_CONTAINER=<container cdn> đọc thêm log của CDN bằng docker logs; log đó còn không được có query string nào.
//   SCAN_VALUES cũng do load-chat.cjs ghi (từ khoá, tên nhóm, tên file, nội dung tin).
// Tìm đúng các giá trị trong SCAN_VALUES và các biến môi trường *PASSWORD*, *SECRET*, cùng các mẫu:
// JWT, địa chỉ email, tham số ticket=, q= và chữ ký s= trên URL.
const { spawnSync } = require('node:child_process')
const { readFileSync } = require('node:fs')
const files = process.argv.slice(2)
const { CDN_CONTAINER } = process.env
if (!files.length && !CDN_CONTAINER) {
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
let total = 0
let empty = false
for (const { name, text, patterns } of logs) {
  // CDN chưa phục vụ gì thì không có gì để quét: không tính là đạt.
  if (patterns !== PATTERNS && !text.trim()) empty = true
  const found = {}
  for (const [value, kind] of values) {
    const n = text.split(value).length - 1
    if (n) found[kind] = (found[kind] ?? 0) + n
  }
  for (const [kind, pattern] of Object.entries(patterns)) {
    const n = text.match(pattern)?.length ?? 0
    if (n) found[kind] = n
  }
  total += Object.values(found).reduce((a, b) => a + b, 0)
  console.log(`${name}: ${text.split('\n').length - 1} dòng, tìm thấy ${JSON.stringify(found)}`)
}
if (empty) console.log('KHÔNG ĐẠT: log của CDN trống, chưa quét được gì')
console.log(total ? `KHÔNG ĐẠT: ${total} lần xuất hiện` : empty ? 'KHÔNG ĐẠT' : 'ĐẠT: 0 lần xuất hiện')
process.exit(total || empty ? 1 : 0)
