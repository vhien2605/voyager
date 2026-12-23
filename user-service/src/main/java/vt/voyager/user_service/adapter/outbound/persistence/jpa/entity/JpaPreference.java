package vt.voyager.user_service.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import vt.voyager.user_service.domain.value.Interest;
import vt.voyager.user_service.domain.value.TravelStyle;

@Entity
@Table(name = "user_preferences")
@Getter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaPreference {
  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "budget_minor")
  private Long budgetMinor;

  @Column(name = "budget_currency")
  private String budgetCurrency;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "user_styles", joinColumns = @JoinColumn(name = "user_id"))
  @Enumerated(EnumType.STRING)
  @Column(name = "style")
  private Set<TravelStyle> styles = new HashSet<>();

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "user_interests", joinColumns = @JoinColumn(name = "user_id"))
  @Enumerated(EnumType.STRING)
  @Column(name = "interest")
  private Set<Interest> interests = new HashSet<>();
}
