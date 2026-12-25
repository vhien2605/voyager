package vt.voyager.place_service.application.usecase;

import java.util.function.Consumer;
import vt.voyager.place_service.application.port.inbound.OdblExportPort;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.OdblExportRepository;
import vt.voyager.place_service.domain.value.OdblRecord;

/**
 * ODbL Export (FR-013, ADR-013). Đọc trong một transaction để danh mục nhất quán suốt lần xuất và
 * để driver đọc theo cursor thay vì nạp hết kết quả.
 */
public class OdblExportUseCase implements OdblExportPort {
  private final OdblExportRepository repository;
  private final TransactionRunner tx;

  public OdblExportUseCase(OdblExportRepository repository, TransactionRunner tx) {
    this.repository = repository;
    this.tx = tx;
  }

  @Override
  public void export(Consumer<OdblRecord> sink) {
    tx.run(() -> repository.forEachOsmRecord(sink));
  }
}
