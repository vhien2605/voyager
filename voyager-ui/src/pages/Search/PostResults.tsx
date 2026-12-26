import { useCallback, useEffect, useState } from 'react'
import { PostList } from '@/components/post/PostList'
import { EmptyState } from '@/components/social/EmptyState'
import { searchService } from '@/services/searchService'
import type { ApiError } from '@/types/api'
import { searchFailure } from '@/utils/searchable'

/** PostList chỉ vẽ `empty` khi đã hỏi hết mà không có bài nào: đó là lúc báo cho tab Tất cả. */
function Report({ onShown }: { onShown: () => void }) {
  useEffect(onShown, [onShown])
  return null
}

/** Bài có đủ các từ; danh sách tải tiếp và thử lại như mọi danh sách bài. */
export function PostResults({ term, onEmpty }: { term: string; onEmpty?: () => void }) {
  // PostList chỉ biết "không tải được"; quá lượt hay chữ không tìm được thì nói thêm ở đây.
  const [refused, setRefused] = useState<ApiError>()
  const load = useCallback(
    (cursor?: string) =>
      searchService.posts(term, cursor).then(
        (page) => {
          setRefused(undefined)
          return page
        },
        (error: ApiError) => {
          setRefused(error.status === 429 || error.status === 400 ? error : undefined)
          throw error
        },
      ),
    [term],
  )

  return (
    <>
      {refused && (
        <p role="alert" className="mb-3 rounded-2xl bg-danger-c p-3 text-sm text-danger">
          {searchFailure(refused, 'Từ khoá cần có chữ hoặc số.')}
        </p>
      )}
      <PostList
        name={`search:${term}`}
        load={load}
        empty={
          onEmpty ? (
            <Report onShown={onEmpty} />
          ) : (
            <EmptyState icon="search_off" title="Không tìm thấy bài viết">
              Bài phải có đủ các từ bạn gõ. Thử bớt từ hoặc gõ từ khác.
            </EmptyState>
          )
        }
      />
    </>
  )
}
