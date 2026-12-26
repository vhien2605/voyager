package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Hashtag và người đăng của những bài mình vừa tương tác, mới nhất trước. */
public record OwnSignals(List<String> hashtags, List<UUID> authors) {
  public static final OwnSignals NONE = new OwnSignals(List.of(), List.of());
}
