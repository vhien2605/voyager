import { useCallback } from 'react'
import { PostList } from '@/components/post/PostList'
import { feedService } from '@/services/feedService'
import type { Relationship } from '@/types/api'

/** Mục Bài viết; quan hệ đổi thì nơi dùng đổi `key` để tải lại theo quyền mới. */
export function ProfilePosts({
  userId,
  relationship,
  onMissing,
}: {
  userId: string
  relationship: Relationship
  onMissing: (userId: string) => void
}) {
  const load = useCallback((cursor?: string) => feedService.ofAuthor(userId, cursor), [userId])
  const missing = useCallback(() => onMissing(userId), [onMissing, userId])

  return (
    <section>
      <h2 className="mb-3 font-display text-lg font-bold">Bài viết</h2>
      <PostList
        name={`author:${userId}:${relationship}`}
        load={load}
        composer={relationship === 'SELF'}
        onMissing={missing}
        empty={
          <p className="rounded-3xl bg-white p-5 text-center text-ink-2 shadow-card">
            Chưa có bài viết nào để hiện.
          </p>
        }
      />
    </section>
  )
}
