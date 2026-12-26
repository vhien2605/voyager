package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.ContentKind;
import vt.voyager.community_service.domain.value.ContentRemovalId;
import vt.voyager.community_service.domain.value.UserId;

/** Một lần gỡ nội dung; ghi một lần, không đổi, không giữ chữ. */
public class ContentRemoval implements Aggregate<ContentRemovalId> {
  private final ContentRemovalId id;
  private final UserId moderator;
  private final UserId author;
  private final ContentKind kind;
  private final UUID contentId;
  private final Instant contentAt;
  private final Instant removedAt;

  private ContentRemoval(
      UserId moderator,
      UserId author,
      ContentKind kind,
      UUID contentId,
      Instant contentAt,
      Instant removedAt) {
    this.id = new ContentRemovalId(UUID.randomUUID());
    this.moderator = moderator;
    this.author = author;
    this.kind = kind;
    this.contentId = contentId;
    this.contentAt = contentAt;
    this.removedAt = removedAt;
  }

  public static ContentRemoval of(
      UserId moderator,
      UserId author,
      ContentKind kind,
      UUID contentId,
      Instant contentAt,
      Instant now) {
    return new ContentRemoval(moderator, author, kind, contentId, contentAt, now);
  }

  /** Gỡ nội dung của chính mình thì không báo. */
  public boolean tellsAuthor() {
    return !author.equals(moderator);
  }

  @Override
  public ContentRemovalId id() {
    return id;
  }

  public UserId moderator() {
    return moderator;
  }

  public UserId author() {
    return author;
  }

  public ContentKind kind() {
    return kind;
  }

  public UUID contentId() {
    return contentId;
  }

  public Instant contentAt() {
    return contentAt;
  }

  public Instant removedAt() {
    return removedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ContentRemoval it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
