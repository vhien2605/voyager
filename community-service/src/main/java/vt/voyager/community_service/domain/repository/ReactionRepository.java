package vt.voyager.community_service.domain.repository;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactionTally;

/** Ghi thì phải đang giữ khoá dòng của bài. */
public interface ReactionRepository extends Repository<Reaction> {
  Optional<Reaction> find(ReactionId id);

  void add(Reaction reaction);

  void save(Reaction reaction);

  void remove(ReactionId id);

  /** Mọi cảm xúc của bài và của bình luận trong bài; dùng khi xoá bài, cùng giao dịch. */
  void removeAllOfPost(UUID postId);

  /** Cộng trừ đúng phần chênh vào cột đếm của bài và tăng revision; null là không có. */
  ReactionTally countOnPost(UUID postId, ReactionKind before, ReactionKind after);
}
