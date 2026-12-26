package vt.voyager.recommend_service.domain.aggregate;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import vt.voyager.recommend_service.domain.value.PostText;
import vt.voyager.recommend_service.domain.value.PostTopic;
import vt.voyager.recommend_service.domain.value.PostWords;
import vt.voyager.recommend_service.domain.value.TopicWords;

/**
 * Bản sao để tìm và đề xuất của một Post, còn hoặc đã xoá, theo Index version của nguồn. Không giữ
 * nguyên văn.
 */
public final class PostCopy implements Aggregate<UUID> {
  private final UUID id;
  private final long version;
  private boolean removed;
  private UUID authorId;
  private Instant createdAt;
  private String visibility;
  private boolean published;
  private boolean broken;
  private boolean shared;
  private int people;
  private Set<String> words = Set.of();
  private Set<String> hashtags = Set.of();
  private Set<PostTopic> topics = Set.of();

  private PostCopy(UUID id, long version) {
    this.id = id;
    this.version = version;
  }

  /**
   * {@code draft} chỉ có khi một bản sửa đang chờ: tìm được theo từ của cả hai bản, còn chủ đề và
   * hashtag là của bản đang hiện.
   */
  public static PostCopy of(
      UUID id,
      long version,
      UUID authorId,
      Instant createdAt,
      String visibility,
      boolean published,
      boolean broken,
      boolean shared,
      int people,
      PostText live,
      PostText draft) {
    var copy = new PostCopy(id, version);
    copy.authorId = authorId;
    copy.createdAt = createdAt;
    copy.visibility = visibility;
    copy.published = published;
    copy.broken = broken;
    copy.shared = shared;
    copy.people = people;
    var words = new LinkedHashSet<>(PostWords.of(live.text()).words());
    if (draft != null) {
      words.addAll(PostWords.of(draft.text()).words());
    }
    copy.words = words;
    copy.hashtags = Set.copyOf(live.hashtags());
    copy.topics = TopicWords.topics(live.text(), live.hashtags());
    return copy;
  }

  public static PostCopy removed(UUID id, long version) {
    var copy = new PostCopy(id, version);
    copy.removed = true;
    return copy;
  }

  @Override
  public UUID id() {
    return id;
  }

  public long version() {
    return version;
  }

  public boolean isRemoved() {
    return removed;
  }

  public UUID authorId() {
    return authorId;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public String visibility() {
    return visibility;
  }

  public boolean published() {
    return published;
  }

  public boolean broken() {
    return broken;
  }

  public boolean shared() {
    return shared;
  }

  public int people() {
    return people;
  }

  public Set<String> words() {
    return words;
  }

  public Set<String> hashtags() {
    return hashtags;
  }

  public Set<PostTopic> topics() {
    return topics;
  }
}
