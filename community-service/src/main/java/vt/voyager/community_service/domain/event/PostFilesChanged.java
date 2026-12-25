package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;

/** File của một bài hoặc bình luận vừa xong hoặc hỏng; chỉ người đưa file lên được báo. */
public record PostFilesChanged(UUID postId, UUID commentId, List<UUID> recipientIds)
    implements DomainEvent {}
