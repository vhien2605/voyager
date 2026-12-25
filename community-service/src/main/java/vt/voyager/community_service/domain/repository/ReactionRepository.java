package vt.voyager.community_service.domain.repository;

import java.util.Optional;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionId;

/** Ghi thì phải đang giữ khoá dòng của bài. */
public interface ReactionRepository extends Repository<Reaction> {
  Optional<Reaction> find(ReactionId id);

  void add(Reaction reaction);

  void save(Reaction reaction);

  void remove(ReactionId id);

  /** Mọi cảm xúc của bài và của bình luận trong bài; dùng khi xoá bài, cùng giao dịch. */
  void removeAllOfPost(PostId post);
}
