import { describe, expect, it } from 'vitest'
import { splitText, tagsOf } from '@/utils/richText'

const an = {
  userId: 'u1',
  username: 'an',
  displayName: 'An',
  avatar: { url512: null, url128: null },
}
/** Chỉ các thẻ, đúng như đã gõ. */
const tags = (text: string) =>
  splitText(text, []).flatMap((it) => (it.kind === 'tag' ? [it.tag] : []))
const whole = (text: string) =>
  splitText(text, [])
    .map((it) => it.raw)
    .join('')

describe('hashtags (FR-021, EC-011)', () => {
  it.each<[string, string[]]>([
    ['#a', []],
    ['#2026', []],
    [`#${'a'.repeat(51)}`, []],
    [`#${'a'.repeat(50)}`, ['a'.repeat(50)]],
    ['#ab', ['ab']],
    ['#2a', ['2a']],
    ['#_a', ['_a']],
    ['#__', []],
    ['#đà_nẵng!', ['đà_nẵng']],
    ['#biển#núi', ['biển']],
    ['a#biển', []],
    ['1#biển', []],
    ['_#biển', []],
    ['(#biển) #núi', ['biển', 'núi']],
    ['##biển', ['biển']],
    ['#ĐÀNẴNG'.normalize('NFD'), ['ĐÀNẴNG'.normalize('NFD')]],
    ['chữ thường', []],
  ])('%s', (text, found) => {
    expect(tags(text)).toEqual(found)
    expect(whole(text)).toBe(text)
  })

  it('counts decomposed letters as one and needs no word before a decomposed one', () => {
    const long = `#${'ẵ'.repeat(50)}`.normalize('NFD')
    expect(tags(long)).toHaveLength(1)
    expect(tags('ẵ#biển'.normalize('NFD'))).toEqual([])
  })

  it('is one tag without case and diacritics, composed or decomposed', () => {
    const all = `#ĐàNẵng #danang #DaNang ${'#ĐÀNẴNG'.normalize('NFD')}`
    expect([...tagsOf(all)]).toEqual(['danang'])
  })

  it('leaves # as text where tags are not links', () => {
    expect(splitText('#biển', [], false)).toEqual([{ kind: 'text', raw: '#biển' }])
  })
})

describe('mentions', () => {
  it('takes only numbers that have an entry', () => {
    const parts = splitText('@[1] và @[2], @[3] @[x]', [
      { number: 1, person: an },
      { number: 2, person: null },
    ])
    expect(parts.filter((it) => it.kind === 'mention')).toEqual([
      { kind: 'mention', raw: '@[1]', person: an },
      { kind: 'mention', raw: '@[2]', person: null },
    ])
    expect(parts.at(-1)).toEqual({ kind: 'text', raw: ', @[3] @[x]' })
  })

  it('sees a tag right after a mention, as the server does on the raw text', () => {
    expect(tags('@[1]#biển')).toEqual(['biển'])
  })
})
