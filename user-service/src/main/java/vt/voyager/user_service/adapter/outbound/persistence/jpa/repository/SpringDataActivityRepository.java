package vt.voyager.user_service.adapter.outbound.persistence.jpa.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaActivity;

public interface SpringDataActivityRepository extends JpaRepository<JpaActivity, UUID> {
  List<JpaActivity> findByUserIdOrderByOccurredAtDesc(UUID userId, Limit limit);

  Page<JpaActivity> findByUserId(UUID userId, Pageable pageable);

  @Transactional
  @Modifying
  @Query(
      value =
          "insert into activity_entries (entry_id, user_id, type, occurred_at, source_key)"
              + " select gen_random_uuid(), :userId, :type, :at, :sourceKey"
              + " where exists (select 1 from users where user_id = :userId)"
              + " on conflict (source_key) do nothing",
      nativeQuery = true)
  void insertOnce(
      @Param("sourceKey") String sourceKey,
      @Param("userId") UUID userId,
      @Param("type") String type,
      @Param("at") Instant at);
}
