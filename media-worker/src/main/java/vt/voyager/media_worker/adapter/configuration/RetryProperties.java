package vt.voyager.media_worker.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Chờ {@code delay} giữa hai lần thử; quá {@code limit} kể từ lỗi đầu thì bỏ cuộc. */
@ConfigurationProperties("voyager.media.retry")
public record RetryProperties(Duration delay, Duration limit) {}
