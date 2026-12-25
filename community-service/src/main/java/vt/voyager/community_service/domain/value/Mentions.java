package vt.voyager.community_service.domain.value;

import java.util.List;
import java.util.Map;
import java.util.Set;
import vt.voyager.community_service.domain.aggregate.Post;

public final class Mentions {
  private Mentions() {}

  public static List<Mention> fresh(String text, List<Mention> saved, List<Mention> requested) {
    return List.of();
  }

  public static MarkedText apply(
      String text, List<Mention> saved, List<Mention> fresh, Map<UserId, String> plain) {
    return new MarkedText(text, text, List.of(), Set.of());
  }

  public static Set<UserId> toNotify(Post post, Viewer author, Set<UserId> added) {
    return Set.of();
  }
}
