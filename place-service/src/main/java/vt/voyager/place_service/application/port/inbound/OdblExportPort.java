package vt.voyager.place_service.application.port.inbound;

import java.util.function.Consumer;
import vt.voyager.place_service.domain.value.OdblRecord;

/** ODbL Export (FR-013): đẩy từng dòng cho {@code sink}, không giữ cả danh mục trong bộ nhớ. */
public interface OdblExportPort {
  void export(Consumer<OdblRecord> sink);
}
