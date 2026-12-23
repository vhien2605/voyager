import { describe, expect, it } from 'vitest'
import { roleLevel } from '@/utils/roles'

const token = (claims: object) =>
  `x.${btoa(JSON.stringify(claims)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')}.y`

describe('roleLevel', () => {
  it('takes the highest realm role in the token', () => {
    expect(roleLevel(token({ realm_access: { roles: ['USER', 'ADMIN', 'MODERATOR'] } }))).toBe(
      'ADMIN',
    )
  })

  it.each([undefined, 'khong-phai-jwt', token({})])('falls back to USER for %s', (value) => {
    expect(roleLevel(value)).toBe('USER')
  })
})
