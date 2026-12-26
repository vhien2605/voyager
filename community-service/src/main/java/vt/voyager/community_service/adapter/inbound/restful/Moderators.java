package vt.voyager.community_service.adapter.inbound.restful;

import jakarta.servlet.http.HttpServletRequest;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** "Kiểm duyệt viên trở lên" theo role trong token. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Moderators {
  public static boolean includes(HttpServletRequest request) {
    return request.isUserInRole("MODERATOR")
        || request.isUserInRole("ADMIN")
        || request.isUserInRole("SUPER_ADMIN");
  }
}
