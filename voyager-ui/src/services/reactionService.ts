import type { ReactionTarget } from '@/hooks/useReaction'
import { http } from '@/services/http'
import type { ChatPerson } from '@/types/api'
import type { ReactionKind, Reactions } from '@/types/post'

export interface ReactionPeoplePage {
  total: number
  counts: Reactions['counts']
  /** Không có người đang chặn nhau với mình hay bị khoá, nên có thể ngắn hơn số. */
  items: { person: ChatPerson; kind: ReactionKind }[]
  nextCursor: string | null
}

const at = ({ type, id }: ReactionTarget) => `/${type}s/${encodeURIComponent(id)}`

export const reactionService = {
  /** Đặt hoặc đổi; gọi lặp cho cùng kết quả. */
  put: async (target: ReactionTarget, kind: ReactionKind) =>
    (await http.put<Reactions>(`${at(target)}/reaction`, { kind })).data,
  remove: async (target: ReactionTarget) =>
    (await http.delete<Reactions>(`${at(target)}/reaction`)).data,
  /** Người bày tỏ, mới nhất trước. */
  people: async (target: ReactionTarget, kind?: ReactionKind, cursor?: string) =>
    (
      await http.get<ReactionPeoplePage>(`${at(target)}/reactions`, {
        params: { kind, cursor },
      })
    ).data,
}
