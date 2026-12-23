package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AvatarTicketResponse;
import vt.voyager.user_service.application.dto.AvatarResult;
import vt.voyager.user_service.application.dto.ConfirmAvatarCommand;
import vt.voyager.user_service.application.dto.CreateAvatarTicketCommand;
import vt.voyager.user_service.application.dto.MediaFailedCommand;
import vt.voyager.user_service.application.dto.MediaReadyCommand;
import vt.voyager.user_service.application.port.inbound.AvatarPort;

@Component
@RequiredArgsConstructor
public class AvatarFacade {
  private final AvatarPort avatars;

  @Transactional
  public AvatarTicketResponse createTicket(UUID userId, String contentType, Long contentLength) {
    var ticket =
        avatars.createTicket(new CreateAvatarTicketCommand(userId, contentType, contentLength));
    return new AvatarTicketResponse(
        ticket.ticketId(), ticket.uploadUrl().toString(), ticket.expiresAt());
  }

  @Transactional
  public AvatarResponse confirmUpload(UUID userId, UUID ticketId) {
    AvatarResult avatar = avatars.confirmUpload(new ConfirmAvatarCommand(userId, ticketId));
    return new AvatarResponse(
        avatar.status(), avatar.url512(), avatar.url128(), avatar.error());
  }

  @Transactional
  public void applyReady(
      UUID eventId, UUID userId, long seq, UUID assetId, String url512, String url128) {
    avatars.applyReady(new MediaReadyCommand(eventId, userId, seq, assetId, url512, url128));
  }

  @Transactional
  public void applyFailed(UUID eventId, UUID userId, long seq, String reason) {
    avatars.applyFailed(new MediaFailedCommand(eventId, userId, seq, reason));
  }
}
