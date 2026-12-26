package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Một bài theo hợp đồng với trình duyệt: trường nào cũng luôn có mặt. */
public record PostResponse(
    UUID id,
    PersonResponse author,
    String text,
    String visibility,
    Instant createdAt,
    Instant editedAt,
    long version,
    boolean commentsOpen,
    int commentCount,
    int shareCount,
    Reactions reactions,
    List<File> attachments,
    List<Mention> mentions,
    SharedPost sharedPost,
    boolean readOnly,
    Publishing publishing) {

  public record Reactions(int total, Map<String, Integer> counts, String mine) {}

  /** {@code small}, {@code medium}, {@code large} là Signed link, chỉ khi {@code READY}. */
  public record File(
      UUID id,
      String kind,
      String status,
      Integer width,
      Integer height,
      Integer durationMs,
      String error,
      String small,
      String medium,
      String large) {}

  public record Mention(int number, PersonResponse person) {}

  public record SharedPost(boolean available, PostResponse post) {}

  /** Chỉ người đăng nhận được. {@code state}: PUBLISHING, CANCELLED, SAVING hoặc SAVE_FAILED. */
  public record Publishing(String state, Draft draft) {}

  public record Draft(
      String text, String visibility, List<File> attachments, List<Mention> mentions) {}
}
