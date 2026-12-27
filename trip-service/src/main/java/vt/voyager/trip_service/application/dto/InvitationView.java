package vt.voyager.trip_service.application.dto;

import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.value.Person;

/** Một lời mời kèm tên người được mời (có thể không biết tên). */
public record InvitationView(Invitation invitation, Person invitee) {}
