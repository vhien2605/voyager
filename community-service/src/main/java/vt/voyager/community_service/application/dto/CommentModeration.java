package vt.voyager.community_service.application.dto;

import java.util.UUID;
import vt.voyager.community_service.domain.value.Viewer;

/** Kết quả bước ngoài giao dịch của việc gỡ một bình luận. */
public record CommentModeration(Viewer moderator, UUID postId, UUID commentId) {}
