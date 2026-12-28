package vt.voyager.user_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.FeedProfileResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.LockedUsersResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.CircleResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.MessageableResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ProfileAccessResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicAvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.UserSummaryResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.UserCopiesResponse;
import vt.voyager.user_service.application.dto.UserCopy;
import vt.voyager.user_service.application.port.inbound.InternalSocialPort;
import vt.voyager.user_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class InternalSocialFacade {
  private final InternalSocialPort social;

  @Transactional(readOnly = true)
  public List<UserSummaryResponse> summaries(List<UUID> ids) {
    return social.summaries(ids).stream()
        .map(
            it ->
                new UserSummaryResponse(
                    it.userId().value(),
                    it.username(),
                    it.displayName(),
                    new PublicAvatarResponse(it.url512(), it.url128())))
        .toList();
  }

  @Transactional(readOnly = true)
  public UserCopiesResponse userCopies(List<UUID> ids) {
    return copies(social.userCopies(ids), null);
  }

  @Transactional(readOnly = true)
  public UserCopiesResponse userCopyPage(UUID after, int limit) {
    var page = social.userCopyPage(after, limit);
    return copies(page.items(), page.next());
  }

  private static UserCopiesResponse copies(List<UserCopy> copies, UUID next) {
    return new UserCopiesResponse(
        copies.stream()
            .map(
                it ->
                    new UserCopiesResponse.Item(
                        it.id(), it.nameKey(), it.username(), it.locked()))
            .toList(),
        next);
  }

  @Transactional(readOnly = true)
  public List<UUID> friendIds(UUID user) {
    return social.friendIds(user);
  }

  @Transactional(readOnly = true)
  public CircleResponse circle(UUID user) {
    var circle = social.circle(user);
    return new CircleResponse(
        values(circle.friends()), values(circle.following()), values(circle.blocked()));
  }

  @Transactional(readOnly = true)
  public List<MessageableResponse> messageable(UUID user, List<UUID> others) {
    return social.messageable(user, others).stream()
        .map(it -> new MessageableResponse(it.userId().value(), it.allowed(), it.blockedByMe()))
        .toList();
  }

  @Transactional(readOnly = true)
  public FeedProfileResponse feedProfile(UUID user) {
    var profile = social.feedProfile(user);
    return new FeedProfileResponse(
        profile.interests(), profile.styles(), profile.personalized());
  }

  @Transactional(readOnly = true)
  public LockedUsersResponse locked() {
    return new LockedUsersResponse(social.lockedIds());
  }

  @Transactional(readOnly = true)
  public ProfileAccessResponse profileAccess(UUID viewer, UUID owner) {
    return new ProfileAccessResponse(social.profileVisible(viewer, owner));
  }

  @Transactional
  public void purgeInvitationLog() {
    social.purgeInvitationLog();
  }

  private static List<UUID> values(List<UserId> users) {
    return users.stream().map(UserId::value).toList();
  }
}
