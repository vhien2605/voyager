package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.PublishingKind;
import vt.voyager.community_service.domain.value.PublishingState;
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
    List<AttachmentView> attachments,
    List<Mention> mentions,
    SharedPost sharedPost,
    Progress publishing) {

  /** {@code person} trống: người đó đang chặn nhau với người xem hoặc bị khoá. */
  public record Mention(int number, Person person) {}

  /** {@code post} trống khi người xem không được xem bài gốc. */
  public record SharedPost(boolean available, PostView post) {}

  /** Chỉ người đăng nhận được; {@code draft} trống khi là bài mới. */
  public record Progress(PublishingKind kind, PublishingState state, DraftView draft) {}

  public record DraftView(
      String text,
      PostVisibility visibility,
      List<AttachmentView> attachments,
      List<Mention> mentions) {}
}
