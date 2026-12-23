import { beforeEach, describe, expect, it, vi } from 'vitest'
import { UserManager } from 'oidc-client-ts'

const manager = {
  getUser: vi.fn(),
  signinRedirect: vi.fn(),
  signinRedirectCallback: vi.fn(),
  signoutRedirect: vi.fn(),
  removeUser: vi.fn(),
  signinSilent: vi.fn(),
}
vi.mock('oidc-client-ts', () => ({
  UserManager: vi.fn(function () {
    return manager
  }),
  WebStorageStateStore: vi.fn(function () {}),
}))
const post = vi.fn()
vi.mock('@/services/http', () => ({ http: { post } }))

const { authService } = await import('@/services/authService')
const { tokenStore } = await import('@/services/tokenStore')

describe('authService', () => {
  beforeEach(() => {
    Object.values(manager).forEach((mock) => mock.mockReset())
    post.mockReset()
  })

  it('asks Keycloak for Vietnamese pages whatever the browser language is', async () => {
    await authService.login()

    expect(UserManager).toHaveBeenCalledWith(expect.objectContaining({ ui_locales: 'vi' }))
  })

  it('revokes the session at the API before ending the Keycloak session', async () => {
    const order: string[] = []
    post.mockImplementation(async () => void order.push('api'))
    manager.signoutRedirect.mockImplementation(async () => void order.push('keycloak'))

    await authService.logout()

    expect(post).toHaveBeenCalledWith('/users/me/logout')
    expect(order).toEqual(['api', 'keycloak'])
  })

  it('keeps the user signed in when the session could not be revoked', async () => {
    post.mockRejectedValue({ status: 503, message: 'x' })

    await expect(authService.logout()).rejects.toMatchObject({ status: 503 })
    expect(manager.signoutRedirect).not.toHaveBeenCalled()
  })

  it('still ends the Keycloak session when the token is already rejected', async () => {
    post.mockRejectedValue({ status: 401, message: 'x' })

    await authService.logout()

    expect(manager.signoutRedirect).toHaveBeenCalled()
  })

  it('sends registration straight to the sign-up form and returns to the asked page', async () => {
    await authService.register()
    await authService.login('/profile')

    expect(manager.signinRedirect).toHaveBeenNthCalledWith(1, { prompt: 'create' })
    expect(manager.signinRedirect).toHaveBeenNthCalledWith(2, { state: '/profile' })
  })

  it('sends a password change to Keycloak and comes back to the profile', async () => {
    await authService.changePassword()

    expect(manager.signinRedirect).toHaveBeenCalledWith({
      state: '/profile',
      extraQueryParams: { kc_action: 'UPDATE_PASSWORD' },
    })
  })

  it('completes the redirect once even when called twice', async () => {
    manager.signinRedirectCallback.mockResolvedValue({ state: '/profile' })

    const [first, second] = await Promise.all([
      authService.completeLogin(),
      authService.completeLogin(),
    ])

    expect(first).toBe('/profile')
    expect(second).toBe('/profile')
    expect(manager.signinRedirectCallback).toHaveBeenCalledTimes(1)
  })

  it('only offers a user whose token is still valid', async () => {
    manager.getUser.mockResolvedValueOnce({ expired: true })
    expect(await authService.currentUser()).toBeNull()

    manager.getUser.mockResolvedValueOnce({ expired: false, access_token: 't' })
    expect(await authService.accessToken()).toBe('t')
  })

  it('tells the realtime connection whether the token could be renewed', async () => {
    manager.signinSilent.mockResolvedValueOnce({ access_token: 'moi' })
    expect(await tokenStore.refresh()).toBe(true)

    manager.signinSilent.mockRejectedValueOnce(new Error('phiên đã hết'))
    expect(await tokenStore.refresh()).toBe(false)
  })
})
