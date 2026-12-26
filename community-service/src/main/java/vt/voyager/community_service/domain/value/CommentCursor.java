package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Vị trí trong danh sách bình luận: giờ viết và mã của dòng cuối đã đọc. */
public record CommentCursor(Instant createdAt, UUID commentId) {}
