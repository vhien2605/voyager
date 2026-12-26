package vt.voyager.community_service.application.dto;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.PostVisibility;

/**
 * Một bài đọc từ kho để lập chỉ mục, chữ còn nguyên mã nhắc tên. Hai trường {@code draft} chỉ có khi
 * bản sửa đang chờ.
 */
public record PostSourceRow(
    UUID id,
    long version,
    UUID authorId,
    Instant createdAt,
    PostVisibility visibility,
    boolean published,
    boolean broken,
    boolean shared,
    long people,
    String text,
    String draftText,
    PostVisibility draftVisibility) {}
