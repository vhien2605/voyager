#!/usr/bin/env node
/**
 * OSRM giả cho e2e (trip-core ADR-031, C-18): `GET /route/v1/driving/{lng1},{lat1};{lng2},{lat2}`
 * trả `Ok` với 15 phút, 5 km và đường thẳng polyline6 giữa hai điểm, để trip-service không gọi OSRM
 * thật khi chạy e2e.
 *
 *   node scripts/fake-osrm.mjs [port]     mặc định 18090
 */
import { createServer } from 'node:http'

const PORT = Number(process.argv[2] ?? process.env.FAKE_OSRM_PORT ?? 18090)

function encode(points) {
  let out = ''
  let last = [0, 0]
  const write = (delta) => {
    let value = delta < 0 ? ~(delta << 1) : delta << 1
    while (value >= 0x20) {
      out += String.fromCharCode((0x20 | (value & 0x1f)) + 63)
      value >>= 5
    }
    out += String.fromCharCode(value + 63)
  }
  for (const [lat, lng] of points) {
    const next = [Math.round(lat * 1e6), Math.round(lng * 1e6)]
    write(next[0] - last[0])
    write(next[1] - last[1])
    last = next
  }
  return out
}

createServer((req, res) => {
  const url = new URL(req.url, `http://127.0.0.1:${PORT}`)
  if (url.pathname === '/health') {
    res.writeHead(200).end('ok')
    return
  }
  const match = url.pathname.match(/^\/route\/v1\/driving\/([^;]+);(.+)$/)
  if (!match) {
    res.writeHead(400, { 'Content-Type': 'application/json' }).end('{"code":"InvalidUrl"}')
    return
  }
  const points = [match[1], match[2]].map((p) => {
    const [lng, lat] = p.split(',').map(Number)
    return [lat, lng]
  })
  const body = { code: 'Ok', routes: [{ duration: 900, distance: 5000, geometry: encode(points) }] }
  res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(body))
}).listen(PORT, '127.0.0.1', () => console.log(`fake-osrm trên ${PORT}`))
