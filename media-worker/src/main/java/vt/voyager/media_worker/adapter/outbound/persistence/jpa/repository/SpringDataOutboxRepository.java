package vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaOutboxEvent;

public interface SpringDataOutboxRepository extends JpaRepository<JpaOutboxEvent, UUID> {

  /** Khoá dòng để hai instance không phát cùng một event. */
  @Query(
      value =
          "select * from outbox_events where published_at is null"
              + " order by created_at limit 50 for update skip locked",
      nativeQuery = true)
  List<JpaOutboxEvent> lockUnpublished();

  @Modifying
  @Query(
      value = "insert into inbox_messages (event_id) values (:eventId) on conflict do nothing",
      nativeQuery = true)
  int insertInbox(@Param("eventId") UUID eventId);

  @Query(
      value = "select exists(select 1 from inbox_messages where event_id = :eventId)",
      nativeQuery = true)
  boolean hasInbox(@Param("eventId") UUID eventId);
}
