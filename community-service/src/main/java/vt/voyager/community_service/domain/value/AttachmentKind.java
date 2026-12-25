package vt.voyager.community_service.domain.value;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import vt.voyager.community_service.domain.aggregate.Attachment;

/** Luật của từng loại file, chỗ duy nhất: xin link tải và gửi tin cùng dùng. */
public enum AttachmentKind {
  IMAGE(Set.of("image/jpeg", "image/png", "image/webp"), 10, Duration.ofMinutes(10), 10),
  VIDEO(Set.of("video/mp4", "video/quicktime", "video/webm"), 100, Duration.ofMinutes(30), 1);

  private final Set<String> types;
  private final long maxBytes;
  private final Duration uploadLink;
  private final int perMessage;

  AttachmentKind(Set<String> types, long maxMib, Duration uploadLink, int perMessage) {
    this.types = types;
    this.maxBytes = maxMib * 1024 * 1024;
    this.uploadLink = uploadLink;
    this.perMessage = perMessage;
  }

  /** Link tải lên sống từng này. */
  public Duration uploadLink() {
    return uploadLink;
  }

  boolean accepts(String contentType, Long size) {
    return contentType != null
        && types.contains(contentType)
        && size != null
        && size >= 1
        && size <= maxBytes;
  }

  /** Bài viết trộn được ảnh và video: tối đa 10 mục, trong đó một video. */
  public static boolean fitOnePost(List<AttachmentKind> kinds) {
    return kinds.size() <= Attachment.MAX_PER_MESSAGE
        && kinds.stream().filter(VIDEO::equals).count() <= VIDEO.perMessage;
  }

  /** Một tin chỉ chứa một loại, không quá số file của loại đó. */
  public static boolean fitOneMessage(List<AttachmentKind> kinds) {
    return kinds.isEmpty()
        || kinds.size() <= kinds.getFirst().perMessage
            && kinds.stream().allMatch(kinds.getFirst()::equals);
  }
}
