package vt.voyager.community_service.application.port.outbound;

import java.util.Optional;
import vt.voyager.community_service.application.dto.RankedPosts;
import vt.voyager.community_service.domain.value.UserId;

/** Lần xếp hạng gần nhất của mỗi người, giữ {@link RankedPosts#KEEP}. Mất thì chỉ phải tính lại. */
public interface RankedPostsStorePort {
  /** Trống khi không có hoặc không đọc được. */
  Optional<RankedPosts> find(UserId user);

  /** Bản tính trước bản đang giữ thì bị bỏ. */
  void save(UserId user, RankedPosts ranked);
}
