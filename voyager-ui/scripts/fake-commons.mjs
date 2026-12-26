#!/usr/bin/env node
/**
 * Server Commons giả cho e2e (place-coverage TC-014, C-18): trả metadata `prop=imageinfo`,
 * thành viên category (`list=categorymembers`) và một ảnh PNG cho mọi file, để place-service
 * không bao giờ gọi Commons thật khi chạy e2e. Mọi URL trả về đều trỏ về chính server này.
 *
 *   node scripts/fake-commons.mjs [port]     mặc định 18089
 */
import { createServer } from 'node:http'
import { crc32, deflateSync } from 'node:zlib'

const PORT = Number(process.argv[2] ?? process.env.FAKE_COMMONS_PORT ?? 18089)
const BASE = `http://127.0.0.1:${PORT}`

/** Metadata theo tên file (không có tiền tố File:). File khác dùng DEFAULT. */
const FILES = {
  'Lô Lô Chải 2022 - NKS.jpg': {
    license: 'cc-by-sa-4.0',
    artist: '<a href="//commons.wikimedia.org/wiki/User:NKSTTSSHNVN">NKSTTSSHNVN</a>',
  },
  'LLC test 1.jpg': { license: 'cc-by-4.0', artist: 'Tác giả A' },
  'LLC test 2.jpg': { license: 'cc0', artist: 'Tác giả B' },
}
const UTM = '?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content='
const DEFAULT = { license: 'cc-by-4.0', artist: 'Fake Commons' }
/** Category → file, đúng thứ tự Commons trả (mới trước). */
const CATEGORIES = { 'Lô Lô Chải': ['LLC test 1.jpg', 'LLC test 2.jpg'] }

function png(width, height, [r, g, b]) {
  const chunk = (type, data) => {
    const len = Buffer.alloc(4)
    len.writeUInt32BE(data.length)
    const body = Buffer.concat([Buffer.from(type, 'ascii'), data])
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(crc32(body))
    return Buffer.concat([len, body, crc])
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header.set([8, 2, 0, 0, 0], 8) // 8 bit, RGB
  const row = Buffer.alloc(1 + width * 3)
  for (let x = 0; x < width; x++) row.set([r, g, b], 1 + x * 3)
  const raw = Buffer.concat(Array.from({ length: height }, () => row))
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0)),
  ])
}
const IMAGE = png(600, 400, [0, 97, 148])

function page(title) {
  const name = title.replace(/^File:/, '')
  const slug = encodeURIComponent(name.replaceAll(' ', '_'))
  const meta = FILES[name] ?? DEFAULT
  return {
    pageid: 1,
    ns: 6,
    title,
    imagerepository: 'local',
    imageinfo: [
      {
        size: IMAGE.length,
        width: 600,
        height: 400,
        // Như Commons thật: url và thumburl mang tham số utm_* (place-service bỏ trước khi lưu).
        thumburl: `${BASE}/img/thumb/500px-${slug}${UTM}thumbnail`,
        thumbwidth: 500,
        url: `${BASE}/img/${slug}${UTM}original`,
        descriptionurl: `${BASE}/wiki/File:${slug}`,
        mime: 'image/jpeg',
        extmetadata: {
          License: { value: meta.license },
          Artist: { value: meta.artist },
          NonFree: { value: 'false' },
        },
      },
    ],
  }
}

function api(params) {
  if (params.get('list') === 'categorymembers') {
    const category = (params.get('cmtitle') ?? '').replace(/^Category:/, '').replaceAll('_', ' ')
    const files = CATEGORIES[category]
    // Category lạ: trang không tồn tại và không có file, như Commons thật.
    const pageInfo = { ns: 14, title: `Category:${category}`, ...(files ? {} : { missing: true }) }
    return {
      query: {
        pages: [pageInfo],
        categorymembers: (files ?? []).map((f) => ({ ns: 6, title: `File:${f}` })),
      },
    }
  }
  const titles = (params.get('titles') ?? '').split('|').filter(Boolean)
  return { batchcomplete: true, query: { pages: titles.map(page) } }
}

const server = createServer((req, res) => {
  const url = new URL(req.url ?? '/', BASE)
  if (url.pathname === '/health') {
    res.writeHead(200, { 'Content-Type': 'text/plain' }).end('ok')
  } else if (url.pathname === '/w/api.php') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' })
    res.end(JSON.stringify(api(url.searchParams)))
  } else if (url.pathname.startsWith('/img/')) {
    res.writeHead(200, { 'Content-Type': 'image/png', 'Content-Length': IMAGE.length }).end(IMAGE)
  } else if (url.pathname.startsWith('/wiki/')) {
    const title = decodeURIComponent(url.pathname.slice('/wiki/'.length))
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' })
    res.end(`<!doctype html><title>${title.replace(/[<>&]/g, '')}</title><h1>Commons giả</h1>`)
  } else {
    res.writeHead(404).end()
  }
})
server.listen(PORT, '127.0.0.1', () => console.log(`[fake-commons] ${BASE}`))
