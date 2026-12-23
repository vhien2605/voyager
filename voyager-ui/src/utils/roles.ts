import type { RoleLevel } from '@/types/api'

/** Thứ tự là thứ tự cấp bậc. */
export const ROLE_LEVELS: RoleLevel[] = ['USER', 'MODERATOR', 'ADMIN', 'SUPER_ADMIN']

/** Chỉ để ẩn hiện giao diện; server tự kiểm quyền trên từng request. */
export function roleLevel(accessToken: string | undefined): RoleLevel {
  try {
    const body = accessToken!.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const roles: string[] = JSON.parse(atob(body)).realm_access.roles
    return ROLE_LEVELS.findLast((level) => roles.includes(level)) ?? 'USER'
  } catch {
    return 'USER'
  }
}
