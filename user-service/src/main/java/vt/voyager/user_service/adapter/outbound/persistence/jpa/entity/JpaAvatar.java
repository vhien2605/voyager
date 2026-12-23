package vt.voyager.user_service.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.value.AvatarStatus;

@Entity
@Table(name = "user_avatars")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaAvatar {
  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "request_seq")
  private long requestSeq;

  @Enumerated(EnumType.STRING)
  private AvatarStatus status;

  @Column(name = "asset_id")
  private UUID assetId;

  private String url512;
  private String url128;
  private String error;

  @Version private long version;

  public JpaAvatar(UUID userId) {
    this.userId = userId;
  }

  public void apply(Avatar avatar) {
    requestSeq = avatar.requestSeq();
    status = avatar.status();
    assetId = avatar.assetId();
    url512 = avatar.url512();
    url128 = avatar.url128();
    error = avatar.error();
  }
}
