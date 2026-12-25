package vt.voyager.media_worker.adapter.configuration;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code workDir} là của riêng một service đang chạy (bị dọn lúc khởi động); {@code timeLimit} tính
 * từ lúc tải file gốc tới khi đổi xong.
 */
@ConfigurationProperties("voyager.media.video")
public record VideoProperties(Path workDir, Duration timeLimit, String ffmpeg, String ffprobe) {}
