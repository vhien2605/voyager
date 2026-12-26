package vt.voyager.user_service.adapter.outbound.persistence.jpa.repository;

import java.util.Optional;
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

  @Query(value = "select email from users where user_id = :userId", nativeQuery = true)
  Optional<String> findEmail(@Param("userId") UUID userId);

  @Query(value = "select user_id from users where email = :email", nativeQuery = true)
  Optional<UUID> findUserIdByEmail(@Param("email") String email);

  @Modifying
  @Query(
      value = "update users set email = :to where user_id = :userId and email = :from",
      nativeQuery = true)
  int changeEmail(
      @Param("userId") UUID userId, @Param("from") String from, @Param("to") String to);

  @Modifying
  @Query(
      value =
          "update users set visibility = :visibility"
              + " where user_id = :userId and visibility <> :visibility",
      nativeQuery = true)
  int changeVisibility(@Param("userId") UUID userId, @Param("visibility") String visibility);

  // Mỗi câu chỉ ghi một cột, không đọc trước: hai máy cùng lưu không ghi đè nhau (lost update),
  // dòng chưa có thì tạo trong chính câu đó.
  @Modifying
  @Query(
      value =
          "insert into user_preferences (user_id, personalized) values (:userId, :personalized)"
              + " on conflict (user_id) do update set personalized = excluded.personalized",
      nativeQuery = true)
  void changePersonalized(
      @Param("userId") UUID userId, @Param("personalized") boolean personalized);

  @Modifying
  @Query(
      value =
          "insert into user_preferences (user_id, invite_dismissed) values (:userId, true)"
              + " on conflict (user_id) do update set invite_dismissed = true",
      nativeQuery = true)
  void dismissInvite(@Param("userId") UUID userId);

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
