package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.FeedProfileResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.LockedUsersResponse;
import vt.voyager.user_service.adapter.inbound.facade.InternalSocialFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.CircleResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.MessageableResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.UserSummaryResponse;

/** Chỉ service gọi được, mỗi đường một scope; gateway không có đường tới đây. */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalSocialController {
  private final InternalSocialFacade facade;

  @GetMapping("/users/summaries")
  public List<UserSummaryResponse> summaries(@RequestParam List<UUID> ids) {
    return facade.summaries(ids);
  }

  /** Scope riêng: {@code profile.internal.read}. */
  @GetMapping("/users/{userId}/feed-profile")
  public FeedProfileResponse feedProfile(@PathVariable UUID userId) {
    return facade.feedProfile(userId);
  }

  @GetMapping("/users/locked")
  public LockedUsersResponse locked() {
    return facade.locked();
  }

  @GetMapping("/social/users/{userId}/friend-ids")
  public List<UUID> friendIds(@PathVariable UUID userId) {
    return facade.friendIds(userId);
  }

  @GetMapping("/social/users/{userId}/circle")
  public CircleResponse circle(@PathVariable UUID userId) {
    return facade.circle(userId);
  }

  @GetMapping("/social/users/{userId}/messageable")
  public List<MessageableResponse> messageable(
      @PathVariable UUID userId, @RequestParam List<UUID> ids) {
    return facade.messageable(userId, ids);
  }
}
