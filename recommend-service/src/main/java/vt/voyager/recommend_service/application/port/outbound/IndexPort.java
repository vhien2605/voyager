package vt.voyager.recommend_service.application.port.outbound;

/** Chính chỉ mục, không phải nội dung của nó. */
public interface IndexPort {

  boolean exists();

  /** Bỏ chỉ mục cũ, tạo chỉ mục trống. */
  void recreate();

  /** Ghi ra đĩa và gộp các phần có bản đã xoá; trả số bản đã xoá còn trong file. */
  long expungeDeleted();
}
