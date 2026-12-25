package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.aggregate.Comment;

/** {@code stored} khi mã này đã gửi rồi, ngược lại {@code draft} để ghi. */
public record CommentCheck(Comment stored, CommentDraft draft) {}
