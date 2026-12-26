package vt.voyager.recommend_service.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Một lượt dọn thử lại tối đa {@code attempts} lần, cách nhau {@code pause}. */
@ConfigurationProperties("voyager.purge")
public record PurgeProperties(int attempts, Duration pause) {}
