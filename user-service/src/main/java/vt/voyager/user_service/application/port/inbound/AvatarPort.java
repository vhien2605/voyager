package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.AvatarResult;
import vt.voyager.user_service.application.dto.AvatarTicketResult;
import vt.voyager.user_service.application.dto.ConfirmAvatarCommand;
import vt.voyager.user_service.application.dto.CreateAvatarTicketCommand;
import vt.voyager.user_service.application.dto.MediaFailedCommand;
import vt.voyager.user_service.application.dto.MediaReadyCommand;

public interface AvatarPort {
  AvatarTicketResult createTicket(CreateAvatarTicketCommand command);

  AvatarResult confirmUpload(ConfirmAvatarCommand command);

  void applyReady(MediaReadyCommand command);

  void applyFailed(MediaFailedCommand command);
}
