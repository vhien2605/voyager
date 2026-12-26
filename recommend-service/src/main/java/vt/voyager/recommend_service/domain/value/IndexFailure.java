package vt.voyager.recommend_service.domain.value;

/** Vì sao một bản sao không ghi được. */
public enum IndexFailure {
  /** Chỉ mục bị khoá ghi, thường vì đầy đĩa. */
  READ_ONLY,
  /** Ghi lại cũng vẫn hỏng. */
  INVALID,
  TEMPORARY
}
