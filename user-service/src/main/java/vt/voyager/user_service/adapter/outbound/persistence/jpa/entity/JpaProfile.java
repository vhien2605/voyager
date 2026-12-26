package vt.voyager.user_service.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Formula;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.ProfileVisibility;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaProfile {
  @Id
  @Column(name = "user_id")
  private UUID userId;

  /** Chỉ đọc ở đây: lưu form hồ sơ không được ghi lại email vừa được đồng bộ từ Keycloak. */
  @Column(updatable = false)
  private String email;

  @Column(name = "display_name")
  private String displayName;

  private String language;
  private String currency;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "ai_consents", joinColumns = @JoinColumn(name = "user_id"))
  @MapKeyColumn(name = "data_group")
  @MapKeyEnumerated(EnumType.STRING)
  @Column(name = "enabled")
  private Map<DataGroup, Boolean> consents;

  private String bio;
  private String location;
  private String phone;

  @Column(name = "birth_date")
  private LocalDate birthDate;

  /** Chỉ đọc ở đây: lưu form hồ sơ không được ghi đè mức vừa đổi bằng câu lệnh riêng. */
  @Enumerated(EnumType.STRING)
  @Column(updatable = false)
  private ProfileVisibility visibility;

  @Version private long version;

  // Hai lựa chọn nằm ở user_preferences, có thể chưa có dòng. Chỉ đọc: ghi bằng câu lệnh riêng.
  @Formula(
      "not exists (select 1 from user_preferences p"
          + " where p.user_id = user_id and not p.personalized)")
  private boolean personalized;

  @Formula(
      "exists (select 1 from user_preferences p"
          + " where p.user_id = user_id and p.invite_dismissed)")
  private boolean inviteDismissed;

  public void apply(Profile profile) {
    displayName = profile.displayName();
    language = profile.language();
    currency = profile.currency();
    bio = profile.bio();
    location = profile.location();
    phone = profile.phone();
    birthDate = profile.birthDate();
    consents.putAll(profile.consents());
  }
}
