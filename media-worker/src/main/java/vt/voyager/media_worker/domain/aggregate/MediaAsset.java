package vt.voyager.media_worker.domain.aggregate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

public record MediaAsset(UUID assetId, UUID ownerId, long requestSeq, Instant createdAt) {

  /**
   * Suy ra từ eventId để lần thử lại ghi đè đúng các khoá cũ. eventId là ngẫu nhiên và không lộ ra
   * ngoài, nên URL công khai vẫn không đoán được.
   */
  public static UUID idFor(UUID eventId) {
    return UUID.nameUUIDFromBytes(("media-asset:" + eventId).getBytes(StandardCharsets.UTF_8));
  }
}
