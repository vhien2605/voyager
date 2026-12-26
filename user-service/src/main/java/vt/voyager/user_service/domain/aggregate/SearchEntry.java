package vt.voyager.user_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;

/** Một từ trong lịch sử, có mã để xoá. {@code folded} là dạng bỏ dấu dùng để so trùng. */
public record SearchEntry(UUID id, String text, String folded, Instant searchedAt)
    implements Entity<UUID> {}
