package vt.voyager.place_service.adapter.configuration;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import vt.voyager.place_service.adapter.outbound.client.GeofabrikPbfSource;
import vt.voyager.place_service.adapter.outbound.client.GooglePlacesTextSearch;
import vt.voyager.place_service.adapter.outbound.client.MediaWikiCommonsClient;
import vt.voyager.place_service.adapter.outbound.client.WdqsWikidataClient;
import vt.voyager.place_service.application.port.inbound.CommonsPhotoPort;
import vt.voyager.place_service.application.port.inbound.GoogleLinkPort;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.application.port.inbound.OdblExportPort;
import vt.voyager.place_service.application.port.inbound.PhotoCoveragePort;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.application.usecase.CommonsPhotoResolverUseCase;
import vt.voyager.place_service.application.usecase.GoogleLinkUseCase;
import vt.voyager.place_service.application.usecase.IngestAdminUseCase;
import vt.voyager.place_service.application.usecase.IngestRunWorker;
import vt.voyager.place_service.application.usecase.OdblExportUseCase;
import vt.voyager.place_service.application.usecase.PhotoCoverageUseCase;
import vt.voyager.place_service.application.usecase.WikidataEnrichmentUseCase;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.GooglePlaceSearch;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfSource;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.port.WikidataClient;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.repository.OdblExportRepository;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.repository.PhotoCoverageRepository;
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
@EnableConfigurationProperties({IngestProperties.class, WikidataProperties.class, CommonsProperties.class})
public class IngestConfig {
  private static final Logger log = LoggerFactory.getLogger(IngestConfig.class);

  @Bean
  ThreadPoolTaskScheduler taskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("scheduling-");
    return scheduler;
  }

  /**
   * Bốn luồng: Ingest Run, Wikidata Enrichment, CommonsPhotoResolver, Google Link (ADR-023). Một
   * job chạy lâu không chặn job khác (NFR-002).
   */
  @Bean
  ThreadPoolTaskScheduler ingestTaskScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(4);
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
      PhotoCandidateRepository photos,
      GoogleLinkRepository googleLinks,
      PhotoCategoryRepository categories,
      PbfSource source,
      PbfReader reader,
      TransactionRunner tx,
      Clock clock,
      MatchPolicy policy,
      IngestProperties ingest) {
    return new IngestRunWorker(
        runs, candidates, places, regions, enrichment, photos, googleLinks, categories, source, reader, tx, clock,
        policy,
        ingest.staleAfter());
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
      WikidataEnrichmentRepository queue,
      PhotoCandidateRepository photos,
      PhotoCategoryRepository categories,
      WikidataClient client,
      TransactionRunner tx,
      Clock clock) {
    return new WikidataEnrichmentUseCase(queue, photos, categories, client, tx, clock);
  }

  @Bean
  MediaWikiCommonsClient commonsClient(CommonsProperties commons, IngestProperties ingest) {
    return new MediaWikiCommonsClient(commons.endpoint(), ingest.userAgent(), commons.timeout());
  }

  @Bean
  CommonsPhotoPort commonsPhotoPort(
      PhotoCandidateRepository queue,
      PhotoCategoryRepository categories,
      MediaWikiCommonsClient client,
      TransactionRunner tx,
      Clock clock,
      CommonsProperties commons) {
    return new CommonsPhotoResolverUseCase(
        queue,
        categories,
        client,
        client,
        tx,
        clock,
        commons.maxPhotosPerPlace(),
        commons.allowedUrlPrefixes(),
        UUID::randomUUID,
        50);
  }

  @Bean
  GooglePlaceSearch googlePlaceSearch(GoogleProperties google) {
    return new GooglePlacesTextSearch(google.baseUrl(), google.apiKey(), Duration.ofSeconds(10));
  }

  @Bean
  GoogleLinkPort googleLinkPort(
      GoogleLinkRepository links, GooglePlaceSearch search, TransactionRunner tx, Clock clock, GoogleProperties google) {
    return new GoogleLinkUseCase(links, search, tx, clock, google.enabled(), IngestConfig::sleep);
  }

  private static void sleep(Duration duration) {
    try {
      Thread.sleep(duration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Bean
  PhotoCoveragePort photoCoveragePort(PhotoCoverageRepository repository, GoogleProperties google) {
    return new PhotoCoverageUseCase(repository, google.enabled());
  }

  @Bean
  OdblExportPort odblExportPort(OdblExportRepository repository, TransactionRunner tx) {
    return new OdblExportUseCase(repository, tx);
  }
}
