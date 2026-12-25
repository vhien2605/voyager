package vt.voyager.user_service.application.dto;

import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;

/** Phần hồ sơ có thể cho User khác xem; không có email, điện thoại, ngày sinh, ngân sách. */
public record PublicProfile(
    UserId userId,
    String username,
    String displayName,
    String avatarUrl512,
    String avatarUrl128,
    String bio,
    String location,
    ProfileVisibility visibility,
    Relationship relationship,
    boolean following,
    boolean blocksViewer) {

  /** Người đang chặn người xem thì ngoài định danh không còn gì về họ (NFR-001, S13). */
  public PublicProfile {
    if (blocksViewer) {
      username = null;
      displayName = null;
      avatarUrl512 = null;
      avatarUrl128 = null;
      bio = null;
      location = null;
    }
  }

  /** Không đủ quyền thì người xem chỉ thấy tên, @username và ảnh. */
  public boolean detailsVisible() {
    return !blocksViewer && visibility.opensTo(relationship);
  }
}
