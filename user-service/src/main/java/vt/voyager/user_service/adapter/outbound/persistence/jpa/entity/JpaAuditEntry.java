package vt.voyager.user_service.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import vt.voyager.user_service.domain.value.AuditAction;
import vt.voyager.user_service.domain.value.AuditResult;

@Entity
@Table(name = "audit_entries")
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaAuditEntry {
  @Id
  @Column(name = "entry_id")
  private UUID entryId;

  @Column(name = "actor_id")
  private UUID actorId;

  @Column(name = "target_id")
  private UUID targetId;

  @Enumerated(EnumType.STRING)
  private AuditAction action;

  private String role;

  @Enumerated(EnumType.STRING)
  private AuditResult result;

  @Column(name = "occurred_at")
  private Instant occurredAt;
}
