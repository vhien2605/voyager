/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/* jsdom không dàn trang; ca thật ở e2e/adaptive.spec.ts. */
describe('phông biểu tượng', () => {
  it('giữ mỗi biểu tượng trong ô vuông 1em khi phông chưa tải được', () => {
    const css = readFileSync(resolve(process.cwd(), 'src/styles/global.css'), 'utf8')
    const rule = /\.material-symbols-outlined\s*\{([^}]*)\}/.exec(css)?.[1] ?? ''

    expect(rule).toContain('display: inline-block')
    expect(rule).toContain('width: 1em')
    expect(rule).toContain('overflow: clip')
  })
})
