package vt.voyager.trip_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.value.TripRole;

/**
 * Trip Invitation (FR-007): lời mời một User vào Trip với vai EDITOR hoặc VIEWER. Invariant: chỉ
 * rời trạng thái {@code PENDING} một lần.
 */
public final class Invitation {
  public enum Status {
    PENDING,
    ACCEPTED,
    DECLINED,
    CANCELLED
  }

  private final UUID id;
  private final UUID tripId;
  private final UUID userId;
  private final TripRole role;
  private Status status;
  private final UUID invitedBy;
  private final Instant createdAt;
  private Instant respondedAt;

  private Invitation(
      UUID id,
      UUID tripId,
      UUID userId,
      TripRole role,
      Status status,
      UUID invitedBy,
      Instant createdAt,
      Instant respondedAt) {
    this.id = id;
    this.tripId = tripId;
    this.userId = userId;
    this.role = role;
    this.status = status;
    this.invitedBy = invitedBy;
    this.createdAt = createdAt;
    this.respondedAt = respondedAt;
  }

  public static Invitation create(
      UUID id, UUID tripId, UUID userId, TripRole role, UUID invitedBy, Instant now) {
    Trip.requireMemberRole(role);
    return new Invitation(id, tripId, userId, role, Status.PENDING, invitedBy, now, null);
  }

  public static Invitation restore(
      UUID id,
      UUID tripId,
      UUID userId,
      TripRole role,
      Status status,
      UUID invitedBy,
      Instant createdAt,
      Instant respondedAt) {
    return new Invitation(id, tripId, userId, role, status, invitedBy, createdAt, respondedAt);
  }

  public void accept(Instant now) {
    respond(Status.ACCEPTED, now);
  }

  public void decline(Instant now) {
    respond(Status.DECLINED, now);
  }

  public void cancel(Instant now) {
    respond(Status.CANCELLED, now);
  }

  private void respond(Status next, Instant now) {
    if (status != Status.PENDING) {
      throw RuleViolationException.conflict("INVITATION_NOT_PENDING");
    }
    status = next;
    respondedAt = now;
  }

  public boolean pending() {
    return status == Status.PENDING;
  }

  public UUID id() {
    return id;
  }

  public UUID tripId() {
    return tripId;
  }

  public UUID userId() {
    return userId;
  }

  public TripRole role() {
    return role;
  }

  public Status status() {
    return status;
  }

  public UUID invitedBy() {
    return invitedBy;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant respondedAt() {
    return respondedAt;
  }
}
