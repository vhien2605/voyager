package vt.voyager.community_service.domain.value;

/** {@code READ_ONLY}: kiểm duyệt viên đang chặn nhau với người đăng, chỉ đọc và gỡ. */
public enum Access {
  NONE,
  READ_ONLY,
  FULL
}
