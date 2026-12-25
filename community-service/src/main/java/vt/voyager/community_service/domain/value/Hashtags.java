package vt.voyager.community_service.domain.value;

import java.util.Set;

public final class Hashtags {
  private Hashtags() {}

  public static Set<String> of(String text) {
    return Set.of();
  }

  public static String searched(String tag) {
    return tag;
  }
}
