package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaActivity;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataActivityRepository;
import vt.voyager.user_service.application.port.outbound.ActivityQueryPort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.Activity;
import vt.voyager.user_service.application.dto.ActivityPage;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ActivityRepositoryImpl implements ActivityRepository, ActivityQueryPort {
  private final SpringDataActivityRepository jpa;

  @Override
  public void append(UserId userId, ActivityType type, Instant occurredAt) {
    jpa.save(new JpaActivity(UUID.randomUUID(), userId.value(), type, occurredAt));
  }

  @Override
  public void appendOnce(AccountEvent event) {
    jpa.insertOnce(
        event.sourceKey(), event.userId().value(), event.type().name(), event.at());
  }

  @Override
  @Transactional
  public void appendAllOnce(List<AccountEvent> events) {
    events.forEach(this::appendOnce);
  }

  @Override
  public ActivityPage page(UserId userId, int page, int size) {
    var found =
        jpa.findByUserId(
            userId.value(), PageRequest.of(page, size, Sort.by("occurredAt").descending()));
    return new ActivityPage(
        found.stream()
            .map(entity -> new Activity(entity.getType(), entity.getOccurredAt()))
            .toList(),
        found.getTotalElements());
  }

  @Override
  public List<Activity> latest(UserId userId, int limit) {
    return jpa.findByUserIdOrderByOccurredAtDesc(userId.value(), Limit.of(limit)).stream()
        .map(entity -> new Activity(entity.getType(), entity.getOccurredAt()))
        .toList();
  }
}
