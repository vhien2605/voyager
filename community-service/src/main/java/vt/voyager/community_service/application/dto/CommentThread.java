package vt.voyager.community_service.application.dto;

/** Một bình luận kèm bình luận gốc của nó; {@code root} trống khi chính nó là gốc. */
public record CommentThread(CommentView comment, CommentView root) {}
