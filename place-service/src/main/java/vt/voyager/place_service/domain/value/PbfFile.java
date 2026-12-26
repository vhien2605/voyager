package vt.voyager.place_service.domain.value;

import java.nio.file.Path;
import java.time.LocalDate;

/** File PBF sẵn sàng để quét, đã kiểm md5. */
public record PbfFile(Path path, LocalDate sourceDate, String md5) {}
