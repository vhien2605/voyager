package vt.voyager.user_service.domain.aggregate;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.value.UserId;

public record UploadTicket(
    UUID ticketId,
    UserId userId,
    String contentType,
    long contentLength,
    String objectKey,
    Instant expiresAt,
    Long confirmedSeq)
    implements Aggregate<UUID> {

  private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp");
  private static final long MAX_BYTES = 5_242_880;

  public static UploadTicket issue(
      UserId userId, String contentType, Long contentLength, Instant expiresAt) {
    if (contentType == null || !TYPES.contains(contentType)) {
      throw new InvalidFieldException("contentType");
    }
    if (contentLength == null || contentLength < 1 || contentLength > MAX_BYTES) {
      throw new InvalidFieldException("contentLength");
    }
    UUID id = UUID.randomUUID();
    return new UploadTicket(
        id, userId, contentType, contentLength, userId.value() + "/" + id, expiresAt, null);
  }

  public UploadTicket confirmed(long seq) {
    return new UploadTicket(
        ticketId, userId, contentType, contentLength, objectKey, expiresAt, seq);
  }

  @Override
  public UUID id() {
    return ticketId;
  }
}
