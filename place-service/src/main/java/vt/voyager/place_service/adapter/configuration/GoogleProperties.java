package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Google Places (ADR-006). Không có {@code apiKey} thì adapter tắt (FR-011 tiêu chí 5). */
@ConfigurationProperties("voyager.google")
public record GoogleProperties(String apiKey, URI baseUrl, int monthlyCallLimit) {}
