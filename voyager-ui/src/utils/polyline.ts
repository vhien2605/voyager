/** Thuật toán polyline của Google; OSRM dùng độ chính xác 6 (`polyline6`). */
export type LatLng = [number, number]

export function decodePolyline(text: string, precision = 6): LatLng[] {
  const factor = 10 ** precision
  const out: LatLng[] = []
  let index = 0
  let lat = 0
  let lng = 0
  const next = () => {
    let result = 0
    let shift = 0
    let byte: number
    do {
      byte = text.charCodeAt(index++) - 63
      result |= (byte & 0x1f) << shift
      shift += 5
    } while (byte >= 0x20)
    return result & 1 ? ~(result >> 1) : result >> 1
  }
  while (index < text.length) {
    lat += next()
    lng += next()
    out.push([lat / factor, lng / factor])
  }
  return out
}

export function encodePolyline(points: LatLng[], precision = 6) {
  const factor = 10 ** precision
  let out = ''
  let last: LatLng = [0, 0]
  const write = (delta: number) => {
    let value = delta < 0 ? ~(delta << 1) : delta << 1
    while (value >= 0x20) {
      out += String.fromCharCode((0x20 | (value & 0x1f)) + 63)
      value >>= 5
    }
    out += String.fromCharCode(value + 63)
  }
  for (const [lat, lng] of points) {
    const next: LatLng = [Math.round(lat * factor), Math.round(lng * factor)]
    write(next[0] - last[0])
    write(next[1] - last[1])
    last = next
  }
  return out
}
