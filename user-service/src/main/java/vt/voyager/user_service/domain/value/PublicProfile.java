package vt.voyager.user_service.domain.value;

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
    boolean following) {

  /** Không đủ quyền thì người xem chỉ thấy tên, @username và ảnh. */
  public boolean detailsVisible() {
    return relationship == Relationship.SELF
        || visibility == ProfileVisibility.MEMBERS
        || (visibility == ProfileVisibility.FRIENDS && relationship == Relationship.FRIENDS);
  }
}
