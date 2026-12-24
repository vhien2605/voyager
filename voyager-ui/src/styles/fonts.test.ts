// @vitest-environment node
/// <reference types="node" />
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { brotliDecompressSync } from 'node:zlib'
import { describe, expect, it } from 'vitest'

const ui = process.cwd()
const theme = resolve(ui, '../infra/keycloak/themes/voyager')
const read = (path: string) => readFileSync(resolve(ui, path), 'utf8')

function files(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name)
    return statSync(path).isDirectory() ? files(path) : [path]
  })
}

/** Các file src không phải test. */
const sources = files(resolve(ui, 'src')).filter((path) => !/\.test\.tsx?$/.test(path))

/** Các khối @font-face của một file CSS, kèm đường dẫn file phông. */
function faces(cssPath: string) {
  const css = readFileSync(cssPath, 'utf8')
  return [...css.matchAll(/@font-face\s*\{([^}]*)\}/g)].map(([, body]) => {
    const get = (name: string) =>
      new RegExp(`(?:^|;)\\s*${name}:\\s*([^;]+)`)
        .exec(body)?.[1]
        .replace(/\s+/g, ' ')
        .replace(/['"]/g, '') ?? ''
    const url = /url\(['"]?([^'")]+)['"]?\)/.exec(body)?.[1] ?? ''
    return {
      family: get('font-family'),
      weight: get('font-weight'),
      display: get('font-display'),
      range: get('unicode-range'),
      file: resolve(dirname(cssPath), url),
    }
  })
}

const textCss = resolve(ui, 'src/styles/fonts.css')
const iconCss = resolve(ui, 'src/styles/icons.css')
const themeCss = join(theme, 'login/resources/css/voyager.css')

describe('phông đóng gói trong dự án', () => {
  it('không còn tham chiếu phông Google ở index.html, src và theme', () => {
    const paths = [resolve(ui, 'index.html'), ...sources, ...files(theme)]
    const bad = paths.filter((path) =>
      /fonts\.(googleapis|gstatic)\.com/.test(readFileSync(path, 'utf8')),
    )
    expect(bad).toEqual([])
  })

  it('khai đủ họ, độ đậm, subset; file là woff2 thật', () => {
    const all = [...faces(textCss), ...faces(iconCss)]
    expect(all.map((f) => `${f.family} ${f.weight} ${f.display}`).sort()).toEqual([
      'Material Symbols Outlined 400 block',
      'Plus Jakarta Sans 200 800 swap',
      'Plus Jakarta Sans 200 800 swap',
      'Plus Jakarta Sans 200 800 swap',
    ])
    for (const face of all) {
      expect(readFileSync(face.file).subarray(0, 4).toString(), face.file).toBe('wOF2')
    }
    // Phông chữ có đủ dấu tiếng Việt.
    expect(
      faces(textCss).some(
        (f) => f.family === 'Plus Jakarta Sans' && f.range.includes('U+1EA0-1EF9'),
      ),
    ).toBe(true)
  })

  it('khai đúng khoảng độ đậm mà file phông có', () => {
    for (const face of faces(textCss)) {
      expect(face.weight, face.file).toBe(weightAxis(face.file))
    }
  })

  it('dùng Plus Jakarta Sans cho cả thân bài, không còn Instrument Sans', () => {
    const tokens = read('src/styles/tokens.css')
    expect(tokens).toContain("--font-sans: 'Plus Jakarta Sans', sans-serif;")
    expect(tokens).toContain("--font-display: 'Plus Jakarta Sans', sans-serif;")
    const left = [...files(resolve(ui, 'src')), ...files(theme)]
      .filter((path) => !/\.test\.tsx?$/.test(path))
      .filter(
        (path) => /instrument/i.test(path) || /Instrument.Sans/i.test(readFileSync(path, 'utf8')),
      )
    expect(left).toEqual([])
  })

  it('theme Keycloak trỏ tới bản sao giống hệt nguồn', () => {
    const copies = faces(themeCss)
    expect(copies.length).toBe(faces(textCss).length)
    for (const [i, face] of faces(textCss).entries()) {
      expect(copies[i].file.startsWith(theme)).toBe(true)
      expect(existsSync(copies[i].file), copies[i].file).toBe(true)
      expect(readFileSync(copies[i].file).equals(readFileSync(face.file))).toBe(true)
    }
  })

  it('kèm giấy phép của từng họ phông', () => {
    expect(read('src/assets/fonts/OFL-plus-jakarta-sans.txt')).toContain('SIL Open Font License')
    expect(existsSync(join(theme, 'login/resources/fonts/OFL-plus-jakarta-sans.txt'))).toBe(true)
    expect(read('src/assets/fonts/LICENSE-material-symbols.txt')).toContain('Apache License')
  })
})

/* Đọc thẳng woff2 bằng brotli có sẵn của Node. */
function woff2(path: string) {
  const font = readFileSync(path)
  let at = 48
  const base128 = () => {
    let value = 0
    let byte: number
    do {
      byte = font[at++]
      value = value * 128 + (byte & 0x7f)
    } while (byte & 0x80)
    return value
  }
  // Chỉ số bảng theo đặc tả WOFF2.
  const GLYF = 10
  const LOCA = 11
  const tables = new Map<number, [number, number]>()
  let offset = 0
  for (let i = 0; i < font.readUInt16BE(12); i++) {
    const flags = font[at++]
    const tag = flags & 0x3f
    if (tag === 0x3f) at += 4
    let length = base128()
    const transformed = tag === GLYF || tag === LOCA ? flags >> 6 === 0 : flags >> 6 !== 0
    if (transformed) length = base128()
    tables.set(tag, [offset, length])
    offset += length
  }
  const data = brotliDecompressSync(font.subarray(at, at + font.readUInt32BE(20)))
  return (tag: number) => {
    const [start, length] = tables.get(tag)!
    return data.subarray(start, start + length)
  }
}

/** Khoảng độ đậm theo trục wght trong bảng fvar. */
function weightAxis(path: string) {
  const fvar = woff2(path)(47)
  const first = fvar.readUInt16BE(4)
  for (let i = 0; i < fvar.readUInt16BE(8); i++) {
    const axis = first + i * fvar.readUInt16BE(10)
    if (fvar.toString('latin1', axis, axis + 4) === 'wght') {
      return `${fvar.readInt32BE(axis + 4) / 65536} ${fvar.readInt32BE(axis + 12) / 65536}`
    }
  }
  return ''
}

/* Biểu tượng là chữ ghép (ligature): tên phải có trong bảng GSUB của phông,
   nên chỉ cần cmap và GSUB. */
function ligatures(path: string) {
  const table = woff2(path)
  const CMAP = 0
  const GSUB = 28

  const cmap = table(CMAP)
  const glyphs = new Map<number, number>()
  for (let i = 0; i < cmap.readUInt16BE(2); i++) {
    const sub = cmap.subarray(cmap.readUInt32BE(8 + i * 8))
    const format = sub.readUInt16BE(0)
    if (format === 12) {
      for (let g = 0; g < sub.readUInt32BE(12); g++) {
        const [start, end, glyph] = [0, 4, 8].map((o) => sub.readUInt32BE(16 + g * 12 + o))
        for (let c = start; c <= end && c < 128; c++) glyphs.set(c, glyph + c - start)
      }
    } else if (format === 4) {
      const n = sub.readUInt16BE(6) / 2
      for (let s = 0; s < n; s++) {
        const word = (row: number) => sub.readUInt16BE(14 + row * n * 2 + (row ? 2 : 0) + s * 2)
        const [end, start, delta, range] = [word(0), word(1), word(2), word(3)]
        for (let c = start; c <= end && c < 128; c++) {
          const glyph = range
            ? sub.readUInt16BE(16 + 3 * n * 2 + s * 2 + range + (c - start) * 2)
            : c
          glyphs.set(c, (glyph + delta) & 0xffff)
        }
      }
    }
  }

  const gsub = table(GSUB)
  const u16 = (o: number) => gsub.readUInt16BE(o)
  const found = new Set<string>()
  const list = u16(8)
  for (let l = 0; l < u16(list); l++) {
    const lookup = list + u16(list + 2 + l * 2)
    for (let s = 0; s < u16(lookup + 4); s++) {
      let sub = lookup + u16(lookup + 6 + s * 2)
      let type = u16(lookup)
      if (type === 7) {
        type = u16(sub + 2)
        sub += gsub.readUInt32BE(sub + 4)
      }
      if (type !== 4) continue
      const coverage = sub + u16(sub + 2)
      const first: number[] = []
      if (u16(coverage) === 1) {
        for (let i = 0; i < u16(coverage + 2); i++) first.push(u16(coverage + 4 + i * 2))
      } else {
        for (let r = 0; r < u16(coverage + 2); r++) {
          const range = coverage + 4 + r * 6
          for (let g = u16(range); g <= u16(range + 2); g++) first.push(g)
        }
      }
      first.forEach((glyph, i) => {
        const set = sub + u16(sub + 6 + i * 2)
        for (let j = 0; j < u16(set); j++) {
          const lig = set + u16(set + 2 + j * 2)
          const rest = Array.from({ length: u16(lig + 2) - 1 }, (_, k) => u16(lig + 4 + k * 2))
          found.add([glyph, ...rest].join())
        }
      })
    }
  }
  return (name: string) => found.has([...name].map((c) => glyphs.get(c.charCodeAt(0))).join())
}

/** Tên biểu tượng dùng trong src. Cách viết mới chưa nhận ra thì test báo lỗi. */
function usedIcons() {
  const names = new Set<string>()
  const unknown: string[] = []
  for (const path of sources.filter((p) => p.endsWith('.tsx'))) {
    const code = readFileSync(path, 'utf8')
    for (const [, name] of code.matchAll(/(?:\bicon[:=]\s*|<Icon name=)['"]([^'"]+)['"]/g)) {
      names.add(name)
    }
    const spans = code.matchAll(/<span[^>]*material-symbols-outlined[^>]*>([\s\S]*?)<\/span>/g)
    for (const [, raw] of spans) {
      const body = raw.trim()
      const choice = /^\{[^?{}]+\?\s*'(\w+)'\s*:\s*'(\w+)'\}$/.exec(body)
      if (/^\w+$/.test(body)) names.add(body)
      else if (choice) choice.slice(1).forEach((name) => names.add(name))
      // Giá trị lấy từ icon: / icon= / <Icon name=, đã gom ở trên.
      else if (!/^\{(icon|name|KINDS\[item\.kind\]\.icon)\}$/.test(body)) unknown.push(body)
    }
  }
  return { names: [...names].sort(), unknown }
}

describe('phông biểu tượng đóng gói', () => {
  it('có đủ mọi biểu tượng mà src dùng', () => {
    const { names, unknown } = usedIcons()
    expect(unknown, 'cách viết biểu tượng chưa được test nhận ra').toEqual([])
    expect(names.length).toBeGreaterThan(20)

    const has = ligatures(faces(iconCss)[0].file)
    expect(has('khong_co_bieu_tuong_nay')).toBe(false)
    expect(names.filter((name) => !has(name))).toEqual([])
  })

  it('tự mang các quy tắc class mà CSS của Google từng cấp', () => {
    const rule = /\.material-symbols-outlined\s*\{([^}]*)\}/.exec(
      readFileSync(iconCss, 'utf8'),
    )?.[1]
    for (const line of [
      "font-family: 'Material Symbols Outlined'",
      'font-size: 24px',
      'line-height: 1;',
      "font-feature-settings: 'liga'",
      '-webkit-font-smoothing: antialiased',
      'white-space: nowrap',
      'direction: ltr',
    ]) {
      expect(rule).toContain(line)
    }
  })
})
