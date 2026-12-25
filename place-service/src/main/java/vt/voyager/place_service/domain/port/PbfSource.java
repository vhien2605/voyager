package vt.voyager.place_service.domain.port;

import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.PbfFile;

/** Chuẩn bị file PBF cho một run: tải và kiểm md5, hoặc dùng lại file đã có (FR-004). */
public interface PbfSource {
  /** Ném {@code IngestFailedException} mã {@code DOWNLOAD_FAILED} hoặc {@code CHECKSUM_MISMATCH}. */
  PbfFile prepare(IngestRun run);
}
