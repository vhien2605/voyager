package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;

/**
 * Bài hoặc bình luận có điều mới để tải lại: file xong hoặc hỏng (chỉ người đưa file lên được báo),
 * bài đang chờ đã hiện hoặc đã huỷ (chỉ người đăng).
 */
public record PostFilesChanged(UUID postId, UUID commentId, List<UUID> recipientIds)
    implements DomainEvent {}
