package vt.voyager.place_service.application.usecase;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfSource;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.CandidatePair;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.ExistingPlace;
import vt.voyager.place_service.domain.value.FieldMerge;
import vt.voyager.place_service.domain.value.IngestCandidate;
import vt.voyager.place_service.domain.value.IngestCounters;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.IngestStage;
import vt.voyager.place_service.domain.value.IngestStatus;
import vt.voyager.place_service.domain.value.Match;
import vt.voyager.place_service.domain.value.MatchPolicy;
import vt.voyager.place_service.domain.value.NearbyPlace;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningHoursParser;
import vt.voyager.place_service.domain.value.PbfFile;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlaceIdV5;
import vt.voyager.place_service.domain.value.StoredCandidate;

/**
 * Chạy Ingest Run qua các bước {@code DOWNLOAD} → {@code SCAN} → {@code MERGE} → {@code DONE}
 * (ADR-010). Mỗi bước ghi mốc; run bị bỏ dở được nhận lại và đi tiếp từ mốc đã ghi. {@code MERGE}
 * dùng một transaction cho mỗi candidate: lỗi của một candidate không làm hỏng run.
 */
public class IngestRunWorker implements IngestWorkerPort {
  static final int INSERT_BATCH = 1_000;
  static final int MERGE_BATCH = 200;
  static final Duration HEARTBEAT_EVERY = Duration.ofSeconds(30);
  static final int MAX_ERROR = 1_000;
  static final String OSM = "OSM";
  static final String WIKIDATA = "WIKIDATA";
  private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final System.Logger LOG = System.getLogger(IngestRunWorker.class.getName());

  private final IngestRunRepository runs;
  private final IngestCandidateRepository candidates;
  private final PlaceWriteRepository places;
  private final RegionRepository regions;
  private final WikidataEnrichmentRepository enrichment;
  private final PhotoCandidateRepository photos;
  private final GoogleLinkRepository googleLinks;
  private final PhotoCategoryRepository categories;
  private final PbfSource source;
  private final PbfReader reader;
  private final TransactionRunner tx;
  private final Clock clock;
  private final MatchPolicy policy;
  private final Duration staleAfter;
  private Instant lastHeartbeat = Instant.MIN;

  public IngestRunWorker(
      IngestRunRepository runs,
      IngestCandidateRepository candidates,
      PlaceWriteRepository places,
      RegionRepository regions,
      WikidataEnrichmentRepository enrichment,
      PhotoCandidateRepository photos,
      GoogleLinkRepository googleLinks,
      PhotoCategoryRepository categories,
      PbfSource source,
      PbfReader reader,
      TransactionRunner tx,
      Clock clock,
      MatchPolicy policy,
      Duration staleAfter) {
    this.runs = runs;
    this.candidates = candidates;
    this.places = places;
    this.regions = regions;
    this.enrichment = enrichment;
    this.photos = photos;
    this.googleLinks = googleLinks;
    this.categories = categories;
    this.source = source;
    this.reader = reader;
    this.tx = tx;
    this.clock = clock;
    this.policy = policy;
    this.staleAfter = staleAfter;
  }

  @Override
  public boolean runOnce() {
    Instant now = clock.instant();
    Optional<IngestRun> claimed = runs.claimNext(now, now.minus(staleAfter));
    claimed.ifPresent(this::process);
    return claimed.isPresent();
  }

  private void process(IngestRun run) {
    UUID id = run.id();
    IngestCounters counters = run.counters();
    lastHeartbeat = clock.instant();
    try {
      IngestStage stage = run.stage();
      Path file = run.sourcePath() == null ? null : Path.of(run.sourcePath());
      LocalDate dataDate = run.sourceDate();
      if (stage == IngestStage.DOWNLOAD) {
        PbfFile pbf = source.prepare(run);
        runs.recordSource(id, pbf);
        file = pbf.path();
        dataDate = pbf.sourceDate();
        stage = IngestStage.SCAN;
        runs.updateStage(id, stage, counters, clock.instant());
      }
      if (stage == IngestStage.SCAN) {
        counters = scan(id, run.province(), file, counters);
        stage = IngestStage.MERGE;
        runs.updateStage(id, stage, counters, clock.instant());
      }
      merge(id, run.province(), dataDate == null ? LocalDate.now(clock.withZone(VIETNAM)) : dataDate);
      counters = counters.withOutcomes(candidates.countOutcomes(id)).withEnriched(enrichment.countForRun(id));
      runs.finish(id, IngestStatus.SUCCEEDED, null, counters, clock.instant());
    } catch (IngestFailedException e) {
      runs.finish(
          id, IngestStatus.FAILED, limit(e.code() + ": " + e.getMessage()), counters, clock.instant());
    } catch (RuntimeException e) {
      LOG.log(System.Logger.Level.ERROR, "Ingest Run " + id + " lỗi ngoài dự kiến", e);
      runs.finish(
          id,
          IngestStatus.FAILED,
          limit("INTERNAL_ERROR: " + e.getClass().getSimpleName()),
          counters,
          clock.instant());
    }
  }

  private IngestCounters scan(UUID id, String province, Path file, IngestCounters counters) {
    var target =
        regions
            .ingestTarget(province)
            .orElseThrow(
                () -> new IngestFailedException("BOUNDARY_INCOMPLETE", "Province chưa có ranh giới"));
    // Quét lại từ đầu: candidate của lần quét dở trước bị xoá (ADR-010).
    candidates.deleteAll(id);
    var batch = new ArrayList<IngestCandidate>();
    var counts =
        IngestScan.run(
            reader,
            file,
            target,
            candidate -> {
              batch.add(candidate);
              if (batch.size() >= INSERT_BATCH) {
                flush(id, batch);
              }
            },
            () -> heartbeat(id));
    flush(id, batch);
    markDuplicatesInSource(id);
    return counters.withScan(counts.read(), counts.skipped(), counts.openingHoursUnparsed());
  }

  private void flush(UUID id, List<IngestCandidate> batch) {
    if (!batch.isEmpty()) {
      var copy = List.copyOf(batch);
      tx.run(() -> candidates.insertBatch(id, copy));
      batch.clear();
      heartbeat(id);
    }
  }

  /** Luật IN_RUN: hai candidate cùng tên, cách nhau trong ngưỡng, đều mơ hồ (EC-009). */
  private void markDuplicatesInSource(UUID id) {
    for (CandidatePair pair : candidates.sameNamePairs(id)) {
      if (policy.near(pair.first(), pair.second())) {
        for (String ref : List.of(pair.firstRef(), pair.secondRef())) {
          candidates.markOutcome(
              id,
              ref,
              CandidateOutcome.AMBIGUOUS,
              MatchPolicy.DUPLICATE_IN_SOURCE,
              null,
              List.of(),
              null);
        }
      }
    }
  }

  private void merge(UUID id, String province, LocalDate dataDate) {
    while (true) {
      List<StoredCandidate> batch = candidates.nextUnprocessed(id, MERGE_BATCH);
      if (batch.isEmpty()) {
        return;
      }
      for (StoredCandidate candidate : batch) {
        try {
          tx.run(() -> mergeOne(id, province, dataDate, candidate));
        } catch (RuntimeException e) {
          candidates.markOutcome(
              id,
              candidate.candidate().osmRef().toString(),
              CandidateOutcome.FAILED,
              null,
              null,
              List.of(),
              limit(e.getClass().getSimpleName() + ": " + e.getMessage()));
        }
      }
      heartbeat(id);
    }
  }

  private void mergeOne(UUID runId, String province, LocalDate dataDate, StoredCandidate stored) {
    IngestCandidate candidate = stored.candidate();
    String ref = candidate.osmRef().toString();
    Optional<NearbyPlace> byWikidata =
        candidate.wikidata() == null
            ? Optional.empty()
            : places.findByRef(WIKIDATA, candidate.wikidata());
    Match match =
        policy.decide(
            ref,
            stored.nameKey(),
            candidate.coordinates(),
            candidate.wikidata(),
            places.findByRef(OSM, ref),
            byWikidata,
            places.seedsByNameKey(province, stored.nameKey()),
            places.nearby(province, candidate.coordinates(), policy.maxDistanceM(), stored.nameKey()));
    Optional<OpeningHours> hours = OpeningHoursParser.parse(candidate.openingHoursRaw());
    Set<PlaceField> offered = offered(candidate, hours);
    switch (match.outcome()) {
      case CREATED -> {
        PlaceId id = PlaceIdV5.of(candidate.osmRef());
        places.insertPlace(id, candidate.name(), province, candidate.destinationCode(), dataDate);
        write(id, candidate, hours, offered, Set.of(), true);
        enrichment.enqueueIfNeeded(id, clock.instant());
        enqueuePhoto(id, candidate);
        candidates.markOutcome(runId, ref, CandidateOutcome.CREATED, null, id, List.of(), null);
      }
      case MERGED -> {
        ExistingPlace existing = places.existing(match.target()).orElseThrow();
        Set<PlaceField> fields =
            FieldMerge.fieldsToWrite(existing.filled(), existing.sources(), offered);
        write(match.target(), candidate, hours, fields, existing.providers(), false);
        places.touch(match.target());
        enrichment.enqueueIfNeeded(match.target(), clock.instant());
        enqueuePhoto(match.target(), candidate);
        candidates.markOutcome(
            runId, ref, CandidateOutcome.MERGED, null, match.target(), match.matches(), null);
      }
      default ->
          candidates.markOutcome(
              runId, ref, CandidateOutcome.AMBIGUOUS, match.reason(), null, match.matches(), null);
    }
  }

  /** place-coverage FR-003: tên file Commons từ thẻ OSM thành Photo Candidate {@code OSM_TAG}. */
  private void enqueuePhoto(PlaceId id, IngestCandidate candidate) {
    // place-coverage FR-008: Place chưa có mã Google thì chờ Google Link (chỉ chạy khi có key).
    googleLinks.enqueue(id, clock.instant());
    if (candidate.commonsFile() != null) {
      photos.enqueue(id, PhotoCandidateSource.OSM_TAG, candidate.commonsFile(), null, clock.instant());
    }
    // ADR-024: category Commons từ thẻ OSM thành Photo Category; cặp đã có thì bỏ qua.
    if (candidate.commonsCategory() != null) {
      categories.enqueue(id, PhotoCategorySource.OSM_TAG, candidate.commonsCategory(), clock.instant());
    }
  }

  private static Set<PlaceField> offered(IngestCandidate candidate, Optional<OpeningHours> hours) {
    var fields = EnumSet.of(PlaceField.NAME, PlaceField.COORDINATES, PlaceField.CATEGORIES);
    if (candidate.address() != null) {
      fields.add(PlaceField.ADDRESS);
    }
    if (candidate.website() != null) {
      fields.add(PlaceField.WEBSITE);
    }
    if (hours.isPresent()) {
      fields.add(PlaceField.OPENING_HOURS);
    }
    return fields;
  }

  private void write(
      PlaceId id,
      IngestCandidate candidate,
      Optional<OpeningHours> hours,
      Set<PlaceField> fields,
      Set<String> providers,
      boolean created) {
    if (fields.contains(PlaceField.NAME) && !created) {
      places.updateName(id, candidate.name());
    }
    if (fields.contains(PlaceField.ADDRESS)) {
      places.updateAddress(id, candidate.address());
    }
    if (fields.contains(PlaceField.COORDINATES)) {
      places.updateCoordinates(id, candidate.coordinates());
    }
    if (fields.contains(PlaceField.WEBSITE)) {
      places.updateWebsite(id, candidate.website());
    }
    if (fields.contains(PlaceField.CATEGORIES)) {
      places.replaceCategories(id, candidate.categories());
    }
    if (fields.contains(PlaceField.OPENING_HOURS)) {
      places.replaceOpeningHours(id, hours.orElseThrow());
    }
    places.setSources(id, fields, DataSource.OSM);
    if (!providers.contains(OSM)) {
      places.addReference(id, OSM, candidate.osmRef().toString());
    }
    String qid = candidate.wikidata();
    // Mỗi mã Q gắn với tối đa một Place: không gắn khi Place khác đã giữ mã đó.
    if (qid != null && !providers.contains(WIKIDATA) && places.findByRef(WIKIDATA, qid).isEmpty()) {
      places.addReference(id, WIKIDATA, qid);
    }
  }

  private void heartbeat(UUID id) {
    Instant now = clock.instant();
    if (!now.isBefore(lastHeartbeat.plus(HEARTBEAT_EVERY))) {
      runs.heartbeat(id, now);
      lastHeartbeat = now;
    }
  }

  private static String limit(String error) {
    return error.length() <= MAX_ERROR ? error : error.substring(0, MAX_ERROR);
  }
}
