package vt.voyager.recommend_service.domain.value;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Danh sách đề xuất: xen kẽ N5, rồi giới hạn số bài của một người đăng N6. */
public record Recommendation(List<UUID> postIds) {
  private static final int WINDOW = 10;
  private static final int PER_AUTHOR = 2;

  /** Một bài đã được xếp hạng ở một trong hai bên. */
  public record Candidate(UUID postId, UUID authorId) {}

  /**
   * Một bài hợp với mình, một bài nhiều người quan tâm, bắt đầu bằng bên hợp; hết một bên thì bên
   * kia lấp vào; bài đã lấy ở bên kia bị bỏ qua.
   */
  public static Recommendation mix(List<Candidate> fitting, List<Candidate> popular, int size) {
    var taken = new LinkedHashMap<UUID, Candidate>();
    int[] next = {0, 0};
    var sides = List.of(fitting, popular);
    for (int side = 0;
        next[0] < fitting.size() || next[1] < popular.size();
        side = 1 - side) {
      var list = sides.get(side);
      while (next[side] < list.size()) {
        var candidate = list.get(next[side]++);
        if (taken.putIfAbsent(candidate.postId(), candidate) == null) {
          break;
        }
      }
    }
    return new Recommendation(spread(new ArrayList<>(taken.values()), size));
  }

  /** Lấy bài đầu tiên chưa vượt giới hạn; không còn bài nào như vậy thì lấy bài đầu. */
  private static List<UUID> spread(List<Candidate> waiting, int size) {
    var chosen = new ArrayList<Candidate>();
    while (chosen.size() < size && !waiting.isEmpty()) {
      var recent = chosen.subList(Math.max(0, chosen.size() - WINDOW + 1), chosen.size());
      int index = 0;
      while (index < waiting.size() && count(recent, waiting.get(index).authorId()) >= PER_AUTHOR) {
        index++;
      }
      chosen.add(waiting.remove(index < waiting.size() ? index : 0));
    }
    return chosen.stream().map(Candidate::postId).toList();
  }

  private static long count(List<Candidate> posts, UUID author) {
    return posts.stream().filter(it -> it.authorId().equals(author)).count();
  }
}
