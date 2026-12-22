import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts'
import { env } from '@/config/env'
import { PATHS } from '@/constants/paths'
import { http } from '@/services/http'
import { tokenStore } from '@/services/tokenStore'
import type { ApiError } from '@/types/api'

let manager: UserManager | undefined
let callback: Promise<string> | undefined

/** Authorization code + PKCE; phiên chỉ sống trong tab (sessionStorage). */
function oidc(): UserManager {
  manager ??= new UserManager({
    authority: env.oidcAuthority,
    client_id: env.oidcClientId,
    redirect_uri: `${window.location.origin}${PATHS.authCallback}`,
    post_logout_redirect_uri: `${window.location.origin}${PATHS.home}`,
    scope: 'openid profile email',
    ui_locales: 'vi',
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  })
  return manager
}

export const authService = {
  currentUser: async (): Promise<User | null> => {
    const user = await oidc().getUser()
    return user && !user.expired ? user : null
  },

  accessToken: async () => (await authService.currentUser())?.access_token,

  login: (returnTo: string = PATHS.home) => oidc().signinRedirect({ state: returnTo }),

  register: () => oidc().signinRedirect({ prompt: 'create' }),

  /** Trả về trang người dùng định mở. StrictMode gọi hai lần nên chỉ đổi code một lần. */
  completeLogin: (): Promise<string> => {
    callback ??= oidc()
      .signinRedirectCallback()
      .then((user) => (typeof user?.state === 'string' ? user.state : PATHS.home))
    return callback
  },

  /** Thu hồi token ở API trước, rồi mới kết thúc phiên Keycloak (ADR-009). */
  logout: async () => {
    try {
      await http.post('/users/me/logout')
    } catch (error) {
      if ((error as ApiError).status !== 401) throw error
    }
    await oidc().signoutRedirect()
  },
}

tokenStore.get = authService.accessToken
