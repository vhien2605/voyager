package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Attachment;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.ReactionKind;

/**
 * Một bài như người xem thấy. {@code myReaction} trống khi chưa bày tỏ; {@code sharedPost} trống khi
 * không phải bài chia sẻ.
 */
public record PostView(
    Post post,
    Person author,
    boolean readOnly,
    ReactionKind myReaction,
    List<Attachment> attachments,
    List<Mention> mentions,
    SharedPost sharedPost) {

  /** {@code person} trống: người đó đang chặn nhau với người xem hoặc bị khoá. */
  public record Mention(int number, Person person) {}

  /** {@code post} trống khi người xem không được xem bài gốc. */
  public record SharedPost(boolean available, PostView post) {}
}
