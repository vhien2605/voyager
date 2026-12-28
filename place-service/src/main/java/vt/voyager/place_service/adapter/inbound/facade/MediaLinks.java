package vt.voyager.place_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.configuration.MediaLinkProperties;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ReviewPhotoResponse;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.value.PhotoStatus;

/**
 * Signed link, nơi duy nhất giữ luật giờ và chữ ký; {@code infra/cdn/s3.js} kiểm đúng luật này. Link
 * sống hơn 5 và tối đa 10 phút, và giống hệt nhau trong một mốc 5 phút nên trình duyệt cache được.
 * Không ghi link vào log, event hay exception.
 */
@Component
@RequiredArgsConstructor
public class MediaLinks {
  private static final long STEP_SECONDS = 300;
  private static final String ALGORITHM = "HmacSHA256";

  private final MediaLinkProperties properties;
  private final Clock clock;

  /** Người gọi chọn ảnh nào được trả: ảnh hỏng và lý do chỉ dành cho người viết. */
  public List<ReviewPhotoResponse> photos(List<ReviewPhoto> photos) {
    return photos.stream().map(this::photo).toList();
  }

  private ReviewPhotoResponse photo(ReviewPhoto it) {
    boolean ready = it.status() == PhotoStatus.READY;
    return new ReviewPhotoResponse(
        it.id().value().toString(),
        it.status().name(),
        it.width(),
        it.height(),
        ready ? link(it.assetId(), "480.jpg") : null,
        ready ? link(it.assetId(), "1080.jpg") : null,
        ready ? link(it.assetId(), "2048.jpg") : null,
        it.error() == null ? null : it.error().name());
  }

  private String link(UUID assetId, String variant) {
    String path = "/voyager-chat/" + assetId + "/" + variant;
    long expires = (clock.instant().getEpochSecond() / STEP_SECONDS + 2) * STEP_SECONDS;
    return properties.baseUrl() + path + "?e=" + expires + "&s=" + signature(path, expires);
  }

  private String signature(String path, long expires) {
    // Mac không dùng chung giữa các thread được; Spring không có sẵn HMAC cho URL.
    try {
      var mac = Mac.getInstance(ALGORITHM);
      mac.init(
          new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
      return HexFormat.of()
          .formatHex(mac.doFinal((path + "\n" + expires).getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
