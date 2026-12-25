package vt.voyager.place_service.domain.value;

/** Kết quả xử lý một ảnh, để repository cập nhật trạng thái (bảng trạng thái, mục 6 SRS). */
public sealed interface PhotoImportOutcome {
  /** Đã ghi cả hai cỡ: STORED. */
  record Stored(String thumbKey, String displayKey) implements PhotoImportOutcome {}

  /** Nguồn hoặc storage lỗi: FAILED, attempts tăng 1. */
  record Failed(String reason) implements PhotoImportOutcome {}

  /** Ảnh REMOVED đã xoá xong object: xoá key. */
  record Cleared() implements PhotoImportOutcome {}

  /** Ảnh REMOVED chưa xoá được object: giữ key để thử lại lượt sau. */
  record ClearFailed(String reason) implements PhotoImportOutcome {}
}
