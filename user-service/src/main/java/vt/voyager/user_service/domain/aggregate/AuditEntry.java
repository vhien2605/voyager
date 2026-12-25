package vt.voyager.user_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.user_service.domain.value.AuditAction;
import vt.voyager.user_service.domain.value.AuditResult;
import vt.voyager.user_service.domain.value.UserId;

/** {@code target} rỗng với thao tác tìm kiếm. */
public record AuditEntry(
    UUID entryId,
    UserId actor,
    UserId target,
    AuditAction action,
    String role,
    AuditResult result,
    Instant occurredAt)
    implements Aggregate<UUID> {
  @Override
  public UUID id() {
    return entryId;
  }
}
