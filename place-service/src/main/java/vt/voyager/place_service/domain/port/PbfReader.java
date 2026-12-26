package vt.voyager.place_service.domain.port;

import java.nio.file.Path;
import vt.voyager.place_service.domain.port.PbfVisitor;

/** Đọc luồng một file PBF; mỗi lần gọi là một lượt đọc trọn file (ADR-011). */
public interface PbfReader {
  /** Ném {@code IngestFailedException} mã {@code PBF_UNREADABLE} khi file hỏng. */
  void read(Path file, PbfVisitor visitor);
}
