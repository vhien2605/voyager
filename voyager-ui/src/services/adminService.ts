import { http } from './http'
import type { Account, AccountList, RoleLevel } from '@/types/api'

const path = (userId: string) => `/admin/users/${userId}`

export const adminService = {
  search: async (q: string, page: number, size: number) =>
    (await http.get<AccountList>('/admin/users', { params: { q, page, size } })).data,
  setLocked: async (userId: string, locked: boolean) =>
    (await http.put<Account>(`${path(userId)}/status`, { locked })).data,
  setRole: async (userId: string, role: RoleLevel, grant: boolean) => {
    const url = `${path(userId)}/roles/${role}`
    return (await (grant ? http.put<Account>(url) : http.delete<Account>(url))).data
  },
}
