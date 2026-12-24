package vt.voyager.user_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.MessageableResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicAvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.UserSummaryResponse;
import vt.voyager.user_service.application.port.inbound.InternalSocialPort;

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
  public List<UUID> friendIds(UUID user) {
    return social.friendIds(user);
  }

  @Transactional(readOnly = true)
  public List<MessageableResponse> messageable(UUID user, List<UUID> others) {
    return social.messageable(user, others).stream()
        .map(it -> new MessageableResponse(it.userId().value(), it.allowed(), it.blockedByMe()))
        .toList();
  }

  @Transactional
  public void purgeInvitationLog() {
    social.purgeInvitationLog();
  }
}
