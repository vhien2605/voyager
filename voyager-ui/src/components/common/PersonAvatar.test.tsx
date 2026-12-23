import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { PersonAvatar } from '@/components/common/PersonAvatar'

const url128 = 'http://cdn/a/128.jpg'
const url512 = 'http://cdn/a/512.jpg'

function show(avatar: { url128: string | null; url512: string | null }, size: 16 | 36 = 36) {
  render(<PersonAvatar person={{ displayName: 'An', avatar }} size={size} />)
  return screen.queryByRole('img')
}

describe('PersonAvatar', () => {
  afterEach(cleanup)

  it('lets the browser pick the file by displayed size and pixel density', () => {
    const image = show({ url128, url512 })!

    expect(image.getAttribute('srcset')).toBe(`${url128} 128w, ${url512} 512w`)
    // Cỡ hiện theo rem của cỡ gốc co giãn (styles/tokens.css): 36 đơn vị = 9rem.
    expect(image.getAttribute('sizes')).toBe('calc(9 * clamp(14px, 0.4vw + 1.1vh, 22px))')
    expect(image.getAttribute('src')).toBe(url128)
  })

  it('asks for less width in a list so a normal screen loads the small file', () => {
    expect(show({ url128, url512 }, 16)!.getAttribute('sizes')).toBe(
      'calc(4 * clamp(14px, 0.4vw + 1.1vh, 22px))',
    )
  })

  it.each([
    [url128, null],
    [null, url512],
  ])('uses the only file there is (%s, %s)', (small, large) => {
    const image = show({ url128: small, url512: large })!

    expect(image.getAttribute('src')).toBe(small ?? large)
    expect(image.hasAttribute('srcset')).toBe(false)
  })

  it('shows the initial without any file', () => {
    expect(show({ url128: null, url512: null })).toBeNull()
    expect(screen.getByText('A')).toBeTruthy()
  })
})
