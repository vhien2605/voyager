package vt.voyager.place_service.application.port.inbound;

/** Một lượt nhập ảnh CC (FR-009). */
public interface PhotoImportPort {
  /** Xử lý tối đa {@code maxItems} ảnh; trả số ảnh đã xử lý. */
  int runOnce(int maxItems);
}
