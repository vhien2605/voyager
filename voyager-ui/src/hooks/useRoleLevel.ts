import { useAuth } from '@/hooks/useAuth'
import { roleLevel } from '@/utils/roles'

export const useRoleLevel = () => roleLevel(useAuth().user?.access_token)
