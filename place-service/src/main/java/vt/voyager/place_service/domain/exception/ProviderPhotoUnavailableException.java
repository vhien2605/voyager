package vt.voyager.place_service.domain.exception;

/** Provider lỗi, trả dữ liệu sai hoặc quá thời hạn. Trang dùng ảnh mặc định (EC-016). */
public class ProviderPhotoUnavailableException extends RuntimeException {
  public ProviderPhotoUnavailableException(String message) {
    super(message);
  }

  public ProviderPhotoUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
