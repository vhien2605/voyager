package vt.voyager.user_service.application.usecase;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.AvatarResult;
import vt.voyager.user_service.application.dto.AvatarTicketResult;
import vt.voyager.user_service.application.dto.ConfirmAvatarCommand;
import vt.voyager.user_service.application.dto.CreateAvatarTicketCommand;
import vt.voyager.user_service.application.dto.MediaFailedCommand;
import vt.voyager.user_service.application.dto.MediaReadyCommand;
import vt.voyager.user_service.application.port.inbound.AvatarPort;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.aggregate.UploadTicket;
import vt.voyager.user_service.domain.event.MediaDeleteRequested;
import vt.voyager.user_service.domain.event.MediaUploadRequested;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.exception.TicketNotFoundException;
import vt.voyager.user_service.domain.exception.UploadMissingException;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.port.ObjectStoragePort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.repository.InboxRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.repository.UploadTicketRepository;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class AvatarUseCase implements AvatarPort {
  private static final Duration TICKET_LIFETIME = Duration.ofMinutes(10);

  private final ProfileRepository profiles;
  private final AvatarRepository avatars;
  private final UploadTicketRepository tickets;
  private final ObjectStoragePort storage;
  private final EventPublisherPort events;
  private final InboxRepository inbox;
  private final ActivityRepository activities;
  private final Clock clock;

  @Override
  public AvatarTicketResult createTicket(CreateAvatarTicketCommand command) {
    UserId userId = new UserId(command.userId());
    Instant expiresAt = clock.instant().plus(TICKET_LIFETIME);
    UploadTicket ticket =
        UploadTicket.issue(userId, command.contentType(), command.contentLength(), expiresAt);
    profiles.findById(userId).orElseThrow(ProfileNotFoundException::new);
    URI url =
        storage.presignUpload(
            ticket.objectKey(), ticket.contentType(), ticket.contentLength(), TICKET_LIFETIME);
    tickets.save(ticket);
    return new AvatarTicketResult(ticket.ticketId(), url, expiresAt);
  }

  @Override
  public AvatarResult confirmUpload(ConfirmAvatarCommand command) {
    UserId userId = new UserId(command.userId());
    UploadTicket ticket =
        tickets
            .findById(command.ticketId())
            .filter(it -> it.userId().equals(userId))
            .orElseThrow(TicketNotFoundException::new);
    Avatar current = current(userId);
    if (ticket.confirmedSeq() != null) {
      return AvatarResult.from(current);
    }
    if (!storage.hasUpload(ticket.objectKey())) {
      throw new UploadMissingException();
    }
    Avatar requested = current.requestNew();
    avatars.save(requested);
    tickets.save(ticket.confirmed(requested.requestSeq()));
    events.publish(
        new MediaUploadRequested(
            userId.value(),
            requested.requestSeq(),
            ticket.objectKey(),
            ticket.contentType()));
    return AvatarResult.from(requested);
  }

  @Override
  public void applyReady(MediaReadyCommand command) {
    if (!inbox.markReceived(command.eventId())) {
      return;
    }
    UserId userId = new UserId(command.userId());
    Avatar avatar = current(userId);
    if (!avatar.isLatest(command.requestSeq())) {
      events.publish(new MediaDeleteRequested(command.assetId()));
      return;
    }
    avatar
        .replacedBy(command.assetId())
        .ifPresent(old -> events.publish(new MediaDeleteRequested(old)));
    avatars.save(avatar.ready(command.assetId(), command.url512(), command.url128()));
    activities.append(userId, ActivityType.AVATAR_CHANGED, clock.instant());
  }

  @Override
  public void applyFailed(MediaFailedCommand command) {
    if (!inbox.markReceived(command.eventId())) {
      return;
    }
    Avatar avatar = current(new UserId(command.userId()));
    if (avatar.isLatest(command.requestSeq())) {
      avatars.save(avatar.failed(command.reason()));
    }
  }

  private Avatar current(UserId userId) {
    return avatars.findById(userId).orElseGet(() -> Avatar.none(userId));
  }
}
