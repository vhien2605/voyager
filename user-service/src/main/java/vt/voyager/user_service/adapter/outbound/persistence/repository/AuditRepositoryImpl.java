package vt.voyager.user_service.adapter.outbound.persistence.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaAuditEntry;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataAuditRepository;
import vt.voyager.user_service.domain.aggregate.AuditEntry;
import vt.voyager.user_service.domain.repository.AuditRepository;

@Repository
@RequiredArgsConstructor
public class AuditRepositoryImpl implements AuditRepository {
  private final SpringDataAuditRepository jpa;

  /** Giao dịch riêng: dòng audit vẫn còn khi thao tác được ghi lại bị rollback. */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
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
