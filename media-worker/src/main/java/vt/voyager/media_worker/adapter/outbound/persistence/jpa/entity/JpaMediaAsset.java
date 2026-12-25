package vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "media_assets")
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaMediaAsset {
  @Id
  @Column(name = "asset_id")
  private UUID assetId;

  @Column(name = "owner_id")
  private UUID ownerId;

  private String kind;

  @Column(name = "request_seq")
  private Long requestSeq;

  @Column(name = "attachment_id")
  private UUID attachmentId;

  @Column(name = "created_at")
  private Instant createdAt;
}
