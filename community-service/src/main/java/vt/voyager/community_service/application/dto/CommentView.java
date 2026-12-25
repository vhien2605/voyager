package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.Attachment;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.ReactionKind;

/** Một bình luận như người xem thấy; {@code myReaction}, {@code attachment} trống khi không có. */
public record CommentView(
    Comment comment,
    Person author,
    ReactionKind myReaction,
    Attachment attachment,
    List<PostView.Mention> mentions) {}
