package vt.voyager.notification_service.application.dto;

import java.time.Instant;
import java.util.UUID;

/** {@code from} là người gây ra việc; {@code requestId} chỉ có ở event lời mời. */
public record SocialEventCommand(
    UUID eventId, Type type, Instant occurredAt, UUID from, UUID to, UUID requestId) {

  public enum Type {
    REQUESTED,
    CLOSED,
    ACCEPTED,
    REMOVED,
    FOLLOWED,
    BLOCKED
  }
}
