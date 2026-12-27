import axios from 'axios'
import { env } from '@/config/env'
import { tokenStore } from '@/services/tokenStore'
import type { ApiError } from '@/types/api'

/** HTTP client dùng chung, tự gắn access token Keycloak. */
export const http = axios.create({
  baseURL: env.apiBaseUrl,
  timeout: 15_000,
})

http.interceptors.request.use(async (config) => {
  const token = await tokenStore.get()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError: ApiError = axios.isAxiosError(error)
      ? {
          status: error.response?.status ?? 0,
          message: error.response?.data?.message ?? error.message,
          field: error.response?.data?.field,
          code: error.response?.data?.code,
          availableAt: error.response?.data?.availableAt,
          retryAt: error.response?.data?.retryAt,
          attachmentIds: error.response?.data?.attachmentIds,
          userIds: error.response?.data?.userIds,
          errors: error.response?.data?.errors,
          currentRevision: error.response?.data?.currentRevision,
        }
      : { status: 0, message: 'Lỗi không xác định' }
    if (apiError.status === 401) void tokenStore.expire()
    return Promise.reject(apiError)
  },
)
