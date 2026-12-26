package vt.voyager.community_service.application.dto;

import java.util.List;

/** Sở thích, phong cách và công tắc cá nhân hoá của một người, từ user-service. */
public record FeedProfile(List<String> interests, List<String> styles, boolean personalized) {
  /** Cũng dùng để mở bảng tin khi không hỏi được (N25). */
  public static final FeedProfile OFF = new FeedProfile(List.of(), List.of(), false);
}
