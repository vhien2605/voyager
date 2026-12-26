package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Bài cuối đã đọc của một danh sách mới nhất trước; trang sau lấy bài đứng sau nó. */
public record PostPosition(Instant createdAt, UUID postId) {}
