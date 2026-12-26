package vt.voyager.recommend_service.application.port.outbound;

/** Chính chỉ mục bài, không phải nội dung của nó. */
public interface PostIndexPort {

  boolean exists();

  void create();

  /** Xoá hẳn các bản đã xoá khỏi file; trả số bản còn lại. */
  long expungeDeleted();
}
