import { describe, expect, it } from 'vitest'
import { decodePolyline, encodePolyline } from '@/utils/polyline'

/** TC-011 bước 8, FR-015. */
describe('polyline', () => {
  it('decodes the reference example at precision 5', () => {
    expect(decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@', 5)).toEqual([
      [38.5, -120.2],
      [40.7, -120.95],
      [43.252, -126.453],
    ])
  })

  it('round-trips six decimals', () => {
    const text = encodePolyline([[21.0285, 105.8542]], 6)
    expect(decodePolyline(text, 6)).toEqual([[21.0285, 105.8542]])
    expect(decodePolyline(text)).toEqual([[21.0285, 105.8542]])
    expect(decodePolyline('')).toEqual([])
  })
})
