package vt.voyager.recommend_service.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Hệ số của ADR-007: cộng 1 điểm là gấp đôi số người, {@code halfLife} ngày tuổi đổi 1 điểm. */
@ConfigurationProperties("voyager.ranking")
public record RankingProperties(
    double interest,
    double style,
    double hashtag,
    double author,
    double friend,
    double halfLife,
    Duration window) {}
