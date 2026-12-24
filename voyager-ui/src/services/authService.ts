import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts'
import { env } from '@/config/env'
import { PATHS } from '@/constants/paths'
import { http } from '@/services/http'
import { tokenStore } from '@/services/tokenStore'

const LOGOUT_WAIT_MS = 3000
let manager: UserManager | undefined
let callback: Promise<string> | undefined
/** Không dùng sự kiện userUnloaded của oidc: đăng xuất chủ động cũng phát nó. */
const expiredListeners = new Set<() => void>()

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

  /** Báo khi API từ chối token; trả về hàm huỷ đăng ký. */
  onExpired: (listener: () => void) => {
    expiredListeners.add(listener)
    return () => {
      expiredListeners.delete(listener)
    }
  },

  accessToken: async () => (await authService.currentUser())?.access_token,

  login: (returnTo: string = PATHS.home) => oidc().signinRedirect({ state: returnTo }),

  register: () => oidc().signinRedirect({ prompt: 'create' }),

  /** Đổi mật khẩu trên trang Keycloak rồi quay về hồ sơ. */
  changePassword: () =>
    oidc().signinRedirect({
      state: PATHS.profile,
      extraQueryParams: { kc_action: 'UPDATE_PASSWORD' },
    }),

  /** Trả về trang người dùng định mở. StrictMode gọi hai lần nên chỉ đổi code một lần. */
  completeLogin: (): Promise<string> => {
    callback ??= oidc()
      .signinRedirectCallback()
      .then((user) => (typeof user?.state === 'string' ? user.state : PATHS.home))
    return callback
  },

  /** Thu hồi token ở API trước, rồi mới kết thúc phiên Keycloak (ADR-009). */
  logout: async () => {
    // Đọc trước: API trả 401 thì phiên trong tab bị xoá, mất id_token.
    const user = await oidc().getUser()
    try {
      await http.post('/users/me/logout', undefined, { timeout: LOGOUT_WAIT_MS })
    } catch {
      // API lỗi hay treo vẫn phải đóng phiên Keycloak; access token tự hết hạn.
    }
    await oidc().signoutRedirect({ id_token_hint: user?.id_token })
  },
}

tokenStore.get = authService.accessToken
tokenStore.refresh = async () => {
  try {
    return Boolean(await oidc().signinSilent())
  } catch {
    return false
  }
}
tokenStore.expire = async () => {
  await oidc().removeUser()
  expiredListeners.forEach((listener) => listener())
}
