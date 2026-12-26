package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CommonsPhotoResolver ({@code voyager.commons.*}, ADR-019). {@code endpoint} là Action API của
 * Commons; test trỏ về máy này. {@code allowedUrlPrefixes} chỉ được đổi trong e2e (server giả).
 */
@ConfigurationProperties("voyager.commons")
public record CommonsProperties(
    boolean enabled,
    URI endpoint,
    Duration pollInterval,
    Duration timeout,
    List<String> allowedUrlPrefixes,
    int maxPhotosPerPlace) {}
