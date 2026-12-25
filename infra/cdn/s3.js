import crypto from 'crypto'

const env = process.env
const REGION = 'us-east-1'

const hmac = (key, text, encoding) => crypto.createHmac('sha256', key).update(text).digest(encoding)

/** So hai chuỗi mà thời gian không cho biết chúng khác nhau từ chỗ nào. */
function same(a, b) {
  if (a.length !== b.length) return false
  let diff = 0
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i)
  return diff === 0
}

/** Signed link: HMAC-SHA256 trên đường dẫn và giờ hết hạn. Thiếu khoá thì không link nào đúng. */
function check(r) {
  const e = r.args.e
  const s = r.args.s
  if (!env.MEDIA_LINK_SECRET || typeof e !== 'string' || typeof s !== 'string') return '0'
  if (!/^\d{1,12}$/.test(e) || Number(e) < Date.now() / 1000) return '0'
  return same(s, hmac(env.MEDIA_LINK_SECRET, r.uri + '\n' + e, 'hex')) ? '1' : '0'
}

/** Giờ ký, một giá trị cho cả yêu cầu. */
function date(r) {
  if (!r.variables.s3_now) r.variables.s3_now = new Date().toISOString().replace(/[-:]|\.\d{3}/g, '')
  return r.variables.s3_now
}

/** Chữ ký S3 V4 cho chặng từ đây tới RustFS. Đường dẫn chỉ có chữ, số, gạch, chấm nên không phải mã hoá. */
function auth(r) {
  const now = date(r)
  const day = now.slice(0, 8)
  const scope = `${day}/${REGION}/s3/aws4_request`
  const headers = 'host;x-amz-content-sha256;x-amz-date'
  const request = [
    'GET',
    r.uri,
    '',
    'host:rustfs:9000',
    'x-amz-content-sha256:UNSIGNED-PAYLOAD',
    `x-amz-date:${now}`,
    '',
    headers,
    'UNSIGNED-PAYLOAD',
  ].join('\n')
  const hash = crypto.createHash('sha256').update(request).digest('hex')
  const key = hmac(hmac(hmac(hmac('AWS4' + env.S3_SECRET_KEY, day), REGION), 's3'), 'aws4_request')
  const signature = hmac(key, ['AWS4-HMAC-SHA256', now, scope, hash].join('\n'), 'hex')
  return `AWS4-HMAC-SHA256 Credential=${env.S3_ACCESS_KEY}/${scope}, SignedHeaders=${headers}, Signature=${signature}`
}

export default { check, date, auth }
