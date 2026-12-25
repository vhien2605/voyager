package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.util.UUID;
import java.util.function.Supplier;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.domain.exception.IngestRunActiveException;
import vt.voyager.place_service.domain.exception.IngestRunNotFoundException;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.ProvinceCode;

/** Kích hoạt Ingest Run và đọc báo cáo (FR-004, FR-012). */
public class IngestAdminUseCase implements IngestAdminPort {
  static final int MAX_SIZE = 200;
  static final int DEFAULT_SIZE = 50;

  private final IngestRunRepository runs;
  private final IngestCandidateRepository candidates;
  private final RegionRepository regions;
  private final Clock clock;
  private final Supplier<UUID> ids;

  public IngestAdminUseCase(
      IngestRunRepository runs,
      IngestCandidateRepository candidates,
      RegionRepository regions,
      Clock clock,
      Supplier<UUID> ids) {
    this.runs = runs;
    this.candidates = candidates;
    this.regions = regions;
    this.clock = clock;
    this.ids = ids;
  }

  @Override
  public IngestRun start(String province) {
    String code = provinceCode(province);
    if (regions.ingestTarget(code).isEmpty()) {
      throw invalidProvince();
    }
    var active = runs.activeRun(code);
    if (active.isPresent()) {
      throw new IngestRunActiveException(active.get());
    }
    return runs.insertPending(ids.get(), code, clock.instant());
  }

  @Override
  public IngestRun findRun(String runId) {
    return runs.findById(runId(runId)).orElseThrow(IngestRunNotFoundException::new);
  }

  @Override
  public CandidatePage candidates(String runId, String outcome, String page, String size) {
    UUID id = runId(runId);
    CandidateOutcome parsed = outcome(outcome);
    int p = number(page, 0);
    int s = number(size, DEFAULT_SIZE);
    if (p < 0 || s < 1 || s > MAX_SIZE) {
      throw new InvalidPlaceInputException("INVALID_PAGE", "page hoặc size không hợp lệ");
    }
    if (runs.findById(id).isEmpty()) {
      throw new IngestRunNotFoundException();
    }
    return candidates.findByOutcome(id, parsed, p, s);
  }

  private static String provinceCode(String raw) {
    try {
      return ProvinceCode.parse(raw).value();
    } catch (RuntimeException e) {
      throw invalidProvince();
    }
  }

  private static InvalidPlaceInputException invalidProvince() {
    return new InvalidPlaceInputException(
        "INVALID_PROVINCE", "Province không tồn tại hoặc chưa cấu hình ranh giới OSM");
  }

  private static UUID runId(String raw) {
    if (raw == null
        || !raw.matches(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
      throw new InvalidPlaceInputException("INVALID_RUN_ID", "Mã Ingest Run không hợp lệ");
    }
    return UUID.fromString(raw);
  }

  private static CandidateOutcome outcome(String raw) {
    for (CandidateOutcome value : CandidateOutcome.values()) {
      if (value.name().equals(raw)) {
        return value;
      }
    }
    throw new InvalidPlaceInputException("INVALID_FILTER", "outcome không hợp lệ");
  }

  private static int number(String raw, int fallback) {
    if (raw == null) {
      return fallback;
    }
    try {
      return Integer.parseInt(raw);
    } catch (NumberFormatException e) {
      throw new InvalidPlaceInputException("INVALID_PAGE", "page hoặc size không phải số");
    }
  }
}
