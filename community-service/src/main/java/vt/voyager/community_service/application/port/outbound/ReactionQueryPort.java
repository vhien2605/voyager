package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.application.dto.Reactor;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.UserId;

/** Đọc cảm xúc cho màn hình; {@code targetId} là bài hoặc bình luận. */
public interface ReactionQueryPort {
  /** Cảm xúc của một người ở các chỗ này; chỗ chưa bày tỏ thì vắng mặt. */
  Map<UUID, ReactionKind> kindsOf(UserId user, Collection<UUID> targetIds);

  /** Người bày tỏ mới nhất trước, sau mốc {@code after}; {@code kind}, {@code after} được null. */
  List<Reactor> newest(
      UUID targetId, ReactionKind kind, Set<UserId> excluded, ReactorCursor after, int limit);
}
