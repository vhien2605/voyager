import { describe, expect, it } from 'vitest'
import { DEFAULT_PHOTOS } from '@/components/place/defaultPhotos'
import { PLACE_CATEGORIES } from '@/constants/places'

// TC-003 (place-coverage): 10 danh mục, 3 mã mới đứng sau 7 mã cũ; mỗi mã có hình minh hoạ riêng.
describe('PLACE_CATEGORIES', () => {
  it('lists the seven old categories then Thiên nhiên, Chợ, Làng bản', () => {
    expect(Object.keys(PLACE_CATEGORIES)).toEqual([
      'ATTRACTION',
      'RESTAURANT',
      'CAFE',
      'BEACH',
      'CULTURE',
      'ENTERTAINMENT',
      'HOTEL',
      'NATURE',
      'MARKET',
      'VILLAGE',
    ])
    expect(Object.values(PLACE_CATEGORIES).slice(7)).toEqual(['Thiên nhiên', 'Chợ', 'Làng bản'])
  })

  it('gives every category its own default illustration', () => {
    // Vite nhúng SVG nhỏ thành data URL, nên chỉ kiểm mỗi mã có ảnh riêng, khác nhau.
    for (const code of ['NATURE', 'MARKET', 'VILLAGE'] as const) {
      expect(DEFAULT_PHOTOS[code]).toBeTruthy()
    }
    expect(Object.keys(DEFAULT_PHOTOS)).toHaveLength(10)
    expect(new Set(Object.values(DEFAULT_PHOTOS)).size).toBe(10)
  })
})
