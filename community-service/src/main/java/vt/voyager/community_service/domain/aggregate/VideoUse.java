package vt.voyager.community_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import vt.voyager.community_service.domain.value.AttachmentId;

/** Một lượt video: lúc xin link, lúc gửi ({@code null} là chưa gửi). */
public class VideoUse implements Entity<AttachmentId> {
  private static final Duration COUNTS_AFTER_SENT = Duration.ofHours(24);

  private final AttachmentId id;
  private final Instant askedAt;
  private Instant sentAt;

  private VideoUse(AttachmentId id, Instant askedAt, Instant sentAt) {
    this.id = id;
    this.askedAt = askedAt;
    this.sentAt = sentAt;
  }

  static VideoUse asked(AttachmentId video, Instant at) {
    return new VideoUse(video, at, null);
  }

  /** Cho repository đọc lại từ kho. */
  public static VideoUse reconstitute(AttachmentId id, Instant askedAt, Instant sentAt) {
    return new VideoUse(id, askedAt, sentAt);
  }

  void sent(Instant at) {
    sentAt = at;
  }

  /** Từ lúc này lượt không còn tính. */
  Instant freeAt() {
    return sentAt == null
        ? askedAt.plus(UploadedFile.SEND_WITHIN)
        : sentAt.plus(COUNTS_AFTER_SENT);
  }

  @Override
  public AttachmentId id() {
    return id;
  }

  public Instant askedAt() {
    return askedAt;
  }

  public Instant sentAt() {
    return sentAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof VideoUse it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
