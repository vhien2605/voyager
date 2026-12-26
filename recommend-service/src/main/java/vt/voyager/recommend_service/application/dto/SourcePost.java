package vt.voyager.recommend_service.application.dto;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.recommend_service.domain.value.PostText;

/** Trạng thái hiện tại của một bài ở nguồn; {@code draft} chỉ có khi một bản sửa đang chờ. */
public record SourcePost(
    UUID id,
    long version,
    UUID authorId,
    Instant createdAt,
    String visibility,
    boolean published,
    boolean broken,
    boolean shared,
    int people,
    PostText live,
    PostText draft) {}
