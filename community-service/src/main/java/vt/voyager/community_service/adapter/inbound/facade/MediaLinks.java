package vt.voyager.community_service.adapter.inbound.facade;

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
import vt.voyager.community_service.adapter.configuration.MediaLinkProperties;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.AttachmentResponse;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;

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

  public List<AttachmentResponse> attachments(List<AttachmentView> files) {
    return files.stream().map(this::attachment).toList();
  }

  public AttachmentResponse attachment(AttachmentView it) {
    boolean ready = it.status() == AttachmentStatus.READY;
    boolean video = it.kind() == AttachmentKind.VIDEO;
    return new AttachmentResponse(
        it.id(),
        it.kind().name(),
        it.status().name(),
        it.width(),
        it.height(),
        it.durationMs(),
        it.error() == null ? null : it.error().name(),
        ready ? link(it.assetId(), video ? "poster.jpg" : "480.jpg") : null,
        ready ? link(it.assetId(), video ? "720.mp4" : "2048.jpg") : null);
  }

  /** File của bài viết có thêm cỡ 1080 cho bảng tin; video không có cỡ giữa. */
  public PostResponse.File postFile(AttachmentView it) {
    var chat = attachment(it);
    boolean picture = it.status() == AttachmentStatus.READY && it.kind() == AttachmentKind.IMAGE;
    return new PostResponse.File(
        chat.id(),
        chat.kind(),
        chat.status(),
        chat.width(),
        chat.height(),
        chat.durationMs(),
        chat.error(),
        chat.small(),
        picture ? link(it.assetId(), "1080.jpg") : null,
        chat.large());
  }

  public String link(UUID assetId, String variant) {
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
