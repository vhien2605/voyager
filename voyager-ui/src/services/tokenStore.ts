/** Nơi http client lấy token mà không phụ thuộc ngược vào authService. */
export const tokenStore: { get: () => Promise<string | undefined> } = {
  get: async () => undefined,
}
