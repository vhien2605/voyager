package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactionTally;
import vt.voyager.community_service.domain.value.Reactor;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.UserId;

/** {@code targetId} là bài hoặc bình luận; ghi thì phải đang giữ khoá dòng của bài. */
public interface ReactionRepository {
  Optional<ReactionKind> find(UUID targetId, UserId user);

  /** Thêm mới, hoặc đổi loại và giữ giờ bày tỏ lần đầu. */
  void put(UUID targetId, UUID postId, UserId user, ReactionKind kind, Instant at);

  void remove(UUID targetId, UserId user);

  /** Cộng trừ đúng phần chênh vào cột đếm của bài và tăng revision; null là không có. */
  ReactionTally countOnPost(UUID postId, ReactionKind before, ReactionKind after);

  /** Cảm xúc của một người ở các chỗ này; chỗ chưa bày tỏ thì vắng mặt. */
  Map<UUID, ReactionKind> kindsOf(UserId user, Collection<UUID> targetIds);

  /** Người bày tỏ mới nhất trước, sau mốc {@code after}; {@code kind}, {@code after} được null. */
  List<Reactor> newest(
      UUID targetId, ReactionKind kind, Set<UserId> excluded, ReactorCursor after, int limit);

  /** Mọi cảm xúc của bài và của bình luận trong bài; dùng khi xoá bài, cùng giao dịch. */
  void removeAllOfPost(UUID postId);
}
