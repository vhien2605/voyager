package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Wikidata Enrichment ({@code voyager.wikidata.*}, ADR-016). {@code endpoint} là WDQS; test trỏ
 * về máy này để không bao giờ gọi mạng thật.
 */
@ConfigurationProperties("voyager.wikidata")
public record WikidataProperties(
    boolean enabled, URI endpoint, Duration pollInterval, Duration timeout) {}
