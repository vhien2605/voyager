package vt.voyager.place_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** Ảnh sắp tải lên; loại, cỡ và số lượng được kiểm ở domain. */
public record PhotoUploadRequest(@NotNull List<File> files) {
  public record File(String contentType, Long size) {}
}
