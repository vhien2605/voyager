package vt.voyager.community_service.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Bản chụp một lần mở bảng tin (ADR-006): những gì quyết định thứ tự. Quyền xem không nằm ở đây.
 *
 * @param openedAt bài đăng sau mốc này không vào trang sau; trống khi không chụp được
 * @param acquaintances người thuộc dòng người quen, kể cả mình
 * @param seen bài trong 30 ngày đã tương tác; trống khi tắt cá nhân hoá
 */
public record Opening(
    Instant openedAt,
    Set<UserId> acquaintances,
    Set<UUID> seen,
    List<UUID> recommended,
    boolean personalized) {

  /** Không chụp được: cả hai dòng chỉ mới nhất trước. */
  public static Opening unranked(Set<UserId> acquaintances) {
    return new Opening(null, acquaintances, Set.of(), List.of(), false);
  }
}
