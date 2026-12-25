package vt.voyager.user_service.domain.repository;

import vt.voyager.user_service.domain.aggregate.AuditEntry;

/** Chỉ ghi thêm. */
public interface AuditRepository extends Repository<AuditEntry> {
  void append(AuditEntry entry);
}
