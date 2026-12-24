package vt.voyager.notification_service.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Chờ {@code delay} giữa hai lần thử; quá {@code limit} kể từ lỗi đầu thì vào DLQ. {@code limit}
 * phải ngắn hơn thời gian giữ lời mời đã đóng và mốc chặn (7 ngày), nếu không event tới muộn lọt.
 */
@ConfigurationProperties("voyager.social-events.retry")
public record RetryProperties(Duration delay, Duration limit) {}
