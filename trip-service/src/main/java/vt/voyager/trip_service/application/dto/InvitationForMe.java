package vt.voyager.trip_service.application.dto;

import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.value.Person;

/** Lời mời chờ của người gọi: Trip nào và OWNER là ai. */
public record InvitationForMe(Invitation invitation, UUID tripId, String tripName, Person owner) {}
