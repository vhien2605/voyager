package vt.voyager.media_worker.domain.aggregate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import vt.voyager.media_worker.domain.value.MediaKind;

/** Ảnh đại diện thuộc một {@code requestSeq}; file của tin nhắn thuộc một {@code attachmentId}. */
public record MediaAsset(
    UUID assetId,
    UUID ownerId,
    MediaKind kind,
    Long requestSeq,
    UUID attachmentId,
    Instant createdAt)
    implements Aggregate<UUID> {

  public MediaAsset {
    boolean avatar = kind == MediaKind.AVATAR;
    if (avatar != (requestSeq != null) || avatar == (attachmentId != null)) {
      throw new IllegalArgumentException("Trường không khớp loại file " + kind);
    }
  }

  @Override
  public UUID id() {
    return assetId;
  }

  public static MediaAsset avatar(UUID assetId, UUID ownerId, long requestSeq, Instant createdAt) {
    return new MediaAsset(assetId, ownerId, MediaKind.AVATAR, requestSeq, null, createdAt);
  }

  /** Ảnh hoặc video của tin nhắn. */
  public static MediaAsset attachment(
      UUID assetId, UUID ownerId, MediaKind kind, UUID attachmentId, Instant createdAt) {
    return new MediaAsset(assetId, ownerId, kind, null, attachmentId, createdAt);
  }

  /**
   * Suy ra từ eventId để lần thử lại ghi đè đúng các khoá cũ. eventId là ngẫu nhiên và không lộ ra
   * ngoài, nên URL công khai vẫn không đoán được.
   */
  public static UUID idFor(UUID eventId) {
    return UUID.nameUUIDFromBytes(("media-asset:" + eventId).getBytes(StandardCharsets.UTF_8));
  }
}
