/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/* WCAG 1.4.11: viền tiêu điểm và nền công tắc phải tương phản ít nhất 3:1 với nền trắng. */
const css = readFileSync(resolve(process.cwd(), 'src/styles/tokens.css'), 'utf8')
const value = (name: string) => new RegExp(`${name}:\\s*([^;]+);`).exec(css)?.[1] ?? ''

function contrastOnWhite(hex: string) {
  const [r, g, b] = [1, 3, 5].map((at) => {
    const c = parseInt(hex.slice(at, at + 2), 16) / 255
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  })
  return 1.05 / (0.2126 * r + 0.7152 * g + 0.0722 * b + 0.05)
}

describe('token tương phản', () => {
  it('viền tiêu điểm là màu đặc đủ đậm, có khe trắng trên nền màu', () => {
    const ring = value('--shadow-focus')
    expect(ring).toContain('0 0 0 2px #fff')
    const colour = /0 0 0 4px (#[0-9a-f]{6})/.exec(ring)?.[1] ?? '#ffffff'
    expect(contrastOnWhite(colour)).toBeGreaterThanOrEqual(3)
  })

  it('nền công tắc lúc tắt đủ đậm', () => {
    const colour = value('--color-control') || '#ffffff'
    expect(contrastOnWhite(colour)).toBeGreaterThanOrEqual(3)
  })
})
