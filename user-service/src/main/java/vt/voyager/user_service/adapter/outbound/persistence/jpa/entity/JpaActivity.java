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
import lombok.Getter;
import lombok.NoArgsConstructor;
import vt.voyager.user_service.domain.value.ActivityType;

@Entity
@Table(name = "activity_entries")
@Getter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaActivity {
  @Id
  @Column(name = "entry_id")
  private UUID entryId;

  @Column(name = "user_id")
  private UUID userId;

  @Enumerated(EnumType.STRING)
  private ActivityType type;

  @Column(name = "occurred_at")
  private Instant occurredAt;
}
