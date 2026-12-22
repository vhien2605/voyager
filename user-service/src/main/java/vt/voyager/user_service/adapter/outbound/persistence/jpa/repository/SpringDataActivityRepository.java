package vt.voyager.user_service.adapter.outbound.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaActivity;

public interface SpringDataActivityRepository extends JpaRepository<JpaActivity, UUID> {
  List<JpaActivity> findByUserIdOrderByOccurredAtDesc(UUID userId, Limit limit);
}
