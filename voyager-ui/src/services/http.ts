import axios from 'axios'
import { env } from '@/config/env'
import type { ApiError } from '@/types/api'

/** HTTP client dùng chung. Gắn token Keycloak tại request interceptor khi tích hợp đăng nhập. */
export const http = axios.create({
  baseURL: env.apiBaseUrl,
  timeout: 15_000,
})

http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError: ApiError = axios.isAxiosError(error)
      ? {
          status: error.response?.status ?? 0,
          message: error.response?.data?.message ?? error.message,
        }
      : { status: 0, message: 'Lỗi không xác định' }
    return Promise.reject(apiError)
  },
)
