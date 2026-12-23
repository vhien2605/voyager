package vt.voyager.user_service.adapter.outbound.persistence.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaAuditEntry;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataAuditRepository;
import vt.voyager.user_service.domain.aggregate.AuditEntry;
import vt.voyager.user_service.domain.repository.AuditRepository;

@Repository
@RequiredArgsConstructor
public class AuditRepositoryImpl implements AuditRepository {
  private final SpringDataAuditRepository jpa;

  @Override
  public void append(AuditEntry entry) {
    jpa.save(
        new JpaAuditEntry(
            entry.entryId(),
            entry.actor().value(),
            entry.target() == null ? null : entry.target().value(),
            entry.action(),
            entry.role(),
            entry.result(),
            entry.occurredAt()));
  }
}
