package vt.voyager.recommend_service.domain.value;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;

/** Tín hiệu đi kèm một câu hỏi đề xuất; dùng xong bỏ, không lưu. */
public record Signals(
    Set<PostTopic> interests,
    Set<PostTopic> styles,
    Set<String> hashtags,
    Set<UUID> authors,
    Set<UUID> friendPosts) {

  public static Signals of(
      Collection<String> interests,
      Collection<String> styles,
      Collection<String> hashtags,
      Collection<UUID> authors,
      Collection<UUID> friendPosts) {
    var wanted = EnumSet.noneOf(PostTopic.class);
    interests.forEach(it -> wanted.add(interest(it)));
    var liked = EnumSet.noneOf(PostTopic.class);
    styles.forEach(it -> liked.addAll(topicsOf(it)));
    return new Signals(
        wanted,
        liked,
        hashtags.stream().collect(Collectors.toSet()),
        authors.stream().collect(Collectors.toSet()),
        friendPosts.stream().collect(Collectors.toSet()));
  }

  public boolean isEmpty() {
    return interests.isEmpty()
        && styles.isEmpty()
        && hashtags.isEmpty()
        && authors.isEmpty()
        && friendPosts.isEmpty();
  }

  private static PostTopic interest(String name) {
    for (var topic : PostTopic.values()) {
      if (topic.name().equals(name)) {
        return topic;
      }
    }
    throw new InvalidFieldException("interests");
  }

  /** N8: phong cách du lịch quy về chủ đề. */
  private static Set<PostTopic> topicsOf(String style) {
    return switch (style) {
      case "CULTURE" -> EnumSet.of(PostTopic.HISTORY);
      case "FOOD" -> EnumSet.of(PostTopic.FOOD);
      case "NATURE" -> EnumSet.of(PostTopic.BEACH, PostTopic.MOUNTAIN);
      case "ADVENTURE" -> EnumSet.of(PostTopic.MOUNTAIN);
      case "RELAXATION" -> EnumSet.of(PostTopic.BEACH, PostTopic.CAFE);
      default -> throw new InvalidFieldException("styles");
    };
  }
}
