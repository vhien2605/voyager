package vt.voyager.place_service.adapter.configuration;

import java.nio.file.Path;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import vt.voyager.place_service.adapter.outbound.client.GeofabrikPbfSource;
import vt.voyager.place_service.adapter.outbound.client.WdqsWikidataClient;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.application.port.inbound.OdblExportPort;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.application.usecase.IngestAdminUseCase;
import vt.voyager.place_service.application.usecase.IngestRunWorker;
import vt.voyager.place_service.application.usecase.OdblExportUseCase;
import vt.voyager.place_service.application.usecase.WikidataEnrichmentUseCase;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfSource;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.port.WikidataClient;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.repository.OdblExportRepository;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.MatchPolicy;

/**
 * Ingest Run (ADR-010, NFR-002). Job nạp chạy trên {@code ingestTaskScheduler} riêng; bean {@code
 * taskScheduler} giữ cho job ảnh scheduler mặc định của nó, vì khai báo một {@code TaskScheduler}
 * bất kỳ sẽ làm Spring Boot không tạo scheduler mặc định nữa.
 */
@Configuration
@EnableConfigurationProperties({IngestProperties.class, WikidataProperties.class})
public class IngestConfig {
  private static final Logger log = LoggerFactory.getLogger(IngestConfig.class);

  @Bean
  ThreadPoolTaskScheduler taskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("scheduling-");
    return scheduler;
  }

  /** Một luồng cho Ingest Run, một cho Wikidata Enrichment. */
  @Bean
  ThreadPoolTaskScheduler ingestTaskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(2);
    scheduler.setThreadNamePrefix("ingest-");
    return scheduler;
  }

  @Bean
  PbfSource pbfSource(IngestProperties ingest, Clock clock) {
    return new GeofabrikPbfSource(
        ingest.downloadUrl(),
        Path.of(ingest.workDir()),
        ingest.hasSourceFile() ? Path.of(ingest.sourceFile().strip()) : null,
        ingest.userAgent(),
        clock);
  }

  @Bean
  MatchPolicy matchPolicy(IngestProperties ingest) {
    return new MatchPolicy(ingest.matchDistanceM(), ingest.similarNameThreshold());
  }

  @Bean
  IngestWorkerPort ingestWorkerPort(
      IngestRunRepository runs,
      IngestCandidateRepository candidates,
      PlaceWriteRepository places,
      RegionRepository regions,
      WikidataEnrichmentRepository enrichment,
      PbfSource source,
      PbfReader reader,
      TransactionRunner tx,
      Clock clock,
      MatchPolicy policy,
      IngestProperties ingest) {
    return new IngestRunWorker(
        runs, candidates, places, regions, enrichment, source, reader, tx, clock, policy, ingest.staleAfter());
  }

  @Bean
  IngestAdminPort ingestAdminPort(
      IngestRunRepository runs,
      IngestCandidateRepository candidates,
      RegionRepository regions,
      Clock clock,
      IngestProperties ingest) {
    if (ingest.effectiveToken() == null) {
      log.warn(
          "INGEST_ADMIN_TOKEN trống hoặc ngắn hơn {} ký tự: /internal/** bị tắt (trả 404)",
          IngestProperties.MIN_TOKEN_LENGTH);
    }
    return new IngestAdminUseCase(runs, candidates, regions, clock, UUID::randomUUID);
  }

  @Bean
  WikidataClient wikidataClient(WikidataProperties wikidata, IngestProperties ingest) {
    return new WdqsWikidataClient(wikidata.endpoint(), ingest.userAgent(), wikidata.timeout());
  }

  @Bean
  WikidataEnrichmentPort wikidataEnrichmentPort(
      WikidataEnrichmentRepository queue, WikidataClient client, TransactionRunner tx, Clock clock) {
    return new WikidataEnrichmentUseCase(queue, client, tx, clock);
  }

  @Bean
  OdblExportPort odblExportPort(OdblExportRepository repository, TransactionRunner tx) {
    return new OdblExportUseCase(repository, tx);
  }
}
