package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.UserId;

/** Người viết một bình luận đang hiện, kèm người viết gốc của nó; gốc thì {@code rootWriter} trống. */
public record CommentWriter(UserId writer, UserId rootWriter) {}
