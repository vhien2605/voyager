package vt.voyager.recommend_service.application.dto;

import java.time.Instant;
import vt.voyager.recommend_service.domain.value.MessageRef;

/** Trạng thái hiện tại của một tin ở nguồn; {@code text} null khi đã thu hồi hoặc là dòng hệ thống. */
public record SourceMessage(MessageRef ref, Instant sentAt, String text) {}
