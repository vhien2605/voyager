package vt.voyager.community_service.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Chờ {@code delay} giữa hai lần thử; quá {@code limit} kể từ lỗi đầu thì vào DLQ. */
@ConfigurationProperties("voyager.social-events.retry")
public record RetryProperties(Duration delay, Duration limit) {}
