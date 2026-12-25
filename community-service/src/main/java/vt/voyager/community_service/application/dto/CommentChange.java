package vt.voyager.community_service.application.dto;

import java.util.UUID;
import vt.voyager.community_service.domain.value.Viewer;

/** Người đã qua cửa quyền xem và được phép sửa hoặc xoá bình luận này. */
public record CommentChange(Viewer viewer, UUID postId, UUID commentId) {}
