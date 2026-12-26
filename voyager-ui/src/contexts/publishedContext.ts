import { createContext } from 'react'
import type { Post } from '@/types/post'

/** Danh sách có ô đăng nhận bài vừa đăng từ chỗ khác trong nó (chia sẻ), để đưa lên đầu ngay. */
export const PublishedContext = createContext<((post: Post) => void) | undefined>(undefined)
