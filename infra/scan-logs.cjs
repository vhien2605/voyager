// Quét log tìm dữ liệu không được lộ (TC-024, NFR-006). Chỉ in số lần và loại, không in giá trị.
//   SCAN_VALUES=<file "loại<TAB>giá trị" do load-social.cjs ghi> node infra/scan-logs.cjs <file log>...
// Tìm đúng các giá trị trong SCAN_VALUES và các biến môi trường *PASSWORD*, *SECRET*, cùng các mẫu:
// JWT, địa chỉ email, tham số ticket= và q= trên URL.
const { readFileSync } = require('node:fs')
const files = process.argv.slice(2)
if (!files.length) {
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
}
let total = 0
for (const file of files) {
  const text = readFileSync(file, 'utf8')
  const found = {}
  for (const [value, kind] of values) {
    const n = text.split(value).length - 1
    if (n) found[kind] = (found[kind] ?? 0) + n
  }
  for (const [kind, pattern] of Object.entries(PATTERNS)) {
    const n = text.match(pattern)?.length ?? 0
    if (n) found[kind] = n
  }
  total += Object.values(found).reduce((a, b) => a + b, 0)
  console.log(`${file.split('/').pop()}: ${text.split('\n').length - 1} dòng, tìm thấy ${JSON.stringify(found)}`)
}
console.log(total ? `KHÔNG ĐẠT: ${total} lần xuất hiện` : 'ĐẠT: 0 lần xuất hiện')
process.exit(total ? 1 : 0)
