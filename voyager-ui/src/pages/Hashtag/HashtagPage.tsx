import { useCallback } from 'react'
import { useParams } from 'react-router'
import { PostList } from '@/components/post/PostList'
import { EmptyState } from '@/components/social/EmptyState'
import { useDocumentTitle } from '@/hooks/useDocumentTitle'
import { useRoleLevel } from '@/hooks/useRoleLevel'
import { TrendingControl } from '@/pages/Hashtag/TrendingControl'
import { feedService } from '@/services/feedService'
import { isTag } from '@/utils/richText'

/** Các bài cùng một hashtag mà người đang xem xem được. */
export function HashtagPage() {
  const { tag = '' } = useParams()
  useDocumentTitle(`#${tag}`)
  // Chỉ để ẩn hiện nút; máy chủ tự kiểm quyền.
  const moderator = useRoleLevel() !== 'USER'
  const load = useCallback((cursor?: string) => feedService.byTag(tag, cursor), [tag])
  // Cùng một câu dù chưa ai dùng thẻ hay không có bài nào cho người này.
  const empty = (
    <EmptyState icon="tag" title="Chưa có bài nào để xem">
      <p className="wrap-anywhere">Viết một bài có #{tag} để bắt đầu câu chuyện về chủ đề này.</p>
    </EmptyState>
  )

  return (
    <>
      {/* Nền xám nhạt của các màn cộng đồng, phủ cả cửa sổ. */}
      <div aria-hidden className="fixed inset-0 -z-10 bg-canvas" />
      <div className="mx-auto flex max-w-2xl flex-col gap-4 py-4">
        <h1 className="rounded-3xl bg-white p-5 font-display text-2xl font-bold wrap-anywhere shadow-card">
          <bdi>#{tag}</bdi>
        </h1>
        {moderator && isTag(tag) && <TrendingControl key={`trending-${tag}`} tag={tag} />}
        {isTag(tag) ? <PostList key={tag} name={`tag:${tag}`} load={load} empty={empty} /> : empty}
      </div>
    </>
  )
}
