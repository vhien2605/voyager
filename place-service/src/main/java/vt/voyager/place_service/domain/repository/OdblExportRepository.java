package vt.voyager.place_service.domain.repository;

import java.util.function.Consumer;
import vt.voyager.place_service.domain.value.OdblRecord;

/** Đọc lần lượt mọi Place có ít nhất một trường nguồn {@code OSM}, theo Place ID (FR-013). */
public interface OdblExportRepository {
  void forEachOsmRecord(Consumer<OdblRecord> sink);
}
