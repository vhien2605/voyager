package vt.voyager.user_service.adapter.outbound.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;

public interface SpringDataProfileRepository extends JpaRepository<JpaProfile, UUID> {

  @Modifying
  @Query(
      value =
          "insert into users (user_id, email, display_name, language, currency)"
              + " values (:userId, :email, :displayName, :language, :currency)"
              + " on conflict do nothing",
      nativeQuery = true)
  int insertIfAbsent(
      @Param("userId") UUID userId,
      @Param("email") String email,
      @Param("displayName") String displayName,
      @Param("language") String language,
      @Param("currency") String currency);

  @Modifying
  @Query(
      value =
          "update users set visibility = :visibility"
              + " where user_id = :userId and visibility <> :visibility",
      nativeQuery = true)
  int changeVisibility(@Param("userId") UUID userId, @Param("visibility") String visibility);

  @Modifying
  @Query(
      value =
          "insert into ai_consents (user_id, data_group, enabled)"
              + " values (:userId, :dataGroup, :enabled) on conflict do nothing",
      nativeQuery = true)
  void insertConsent(
      @Param("userId") UUID userId,
      @Param("dataGroup") String dataGroup,
      @Param("enabled") boolean enabled);
}
