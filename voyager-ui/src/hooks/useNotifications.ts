import { useContext } from 'react'
import { NotificationsContext } from '@/contexts/notificationsContext'

export const useNotifications = () => useContext(NotificationsContext)
