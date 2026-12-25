package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.Viewer;

/** {@code stored} khi mã này đã gửi rồi, ngược lại {@code draft} để ghi. */
public record CommentCheck(Viewer viewer, Comment stored, CommentDraft draft) {}
