package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaActivity;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataActivityRepository;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ActivityRepositoryImpl implements ActivityRepository {
  private final SpringDataActivityRepository jpa;

  @Override
  public void append(UserId userId, ActivityType type, Instant occurredAt) {
    jpa.save(new JpaActivity(UUID.randomUUID(), userId.value(), type, occurredAt));
  }
}
