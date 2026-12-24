/** Nơi http client lấy token mà không phụ thuộc ngược vào authService. */
export const tokenStore: {
  get: () => Promise<string | undefined>
  /** API từ chối token: bỏ phiên trong tab để lần tải sau đăng nhập lại. */
  expire: () => Promise<void>
  /** Xin token mới ngay; false là phiên đăng nhập đã hết. */
  refresh: () => Promise<boolean>
} = {
  get: async () => undefined,
  expire: async () => {},
  refresh: async () => false,
}
