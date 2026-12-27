package vt.voyager.trip_service.adapter.inbound.facade;

import vt.voyager.trip_service.adapter.inbound.restful.dto.response.InvitationResponse;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.value.Person;
import java.util.Comparator;
import java.util.List;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.DestinationResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.MemberResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.PhotoResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripCardResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripDetailResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.TripPageResponse;
import vt.voyager.trip_service.application.dto.TripView;
import vt.voyager.trip_service.domain.value.TripGoal;
import vt.voyager.trip_service.domain.value.TripPage;
import vt.voyager.trip_service.domain.value.TripSummary;

/** Đổi kết quả của use case sang DTO của API. */
final class TripResponses {
  private TripResponses() {}

  static TripDetailResponse detail(TripView view, Integer movedToUnscheduled) {
    var trip = view.trip();
    var d = trip.details();
    var members =
        trip.members().stream()
            .map(m -> member(view.person(m.userId()), m.role().name()))
            .toList();
    var pending =
        view.pendingInvitations() == null
            ? null
            : view.pendingInvitations().stream()
                .map(i -> invitation(i, view.person(i.userId())))
                .toList();
    return new TripDetailResponse(
        trip.id(),
        d.name(),
        trip.status().name(),
        d.startDate(),
        d.endDate(),
        trip.destinations().stream().map(DestinationResponse::of).toList(),
        view.extras().activityCount(),
        d.budgetVnd(),
        view.viewerRole().name(),
        PhotoResponse.of(view.extras().cover()),
        trip.updatedAt(),
        d.description(),
        d.travelers(),
        d.goals().stream().sorted(Comparator.naturalOrder()).map(TripGoal::name).toList(),
        d.goalNote(),
        trip.revision(),
        members,
        pending,
        d.dayCount(),
        movedToUnscheduled);
  }

  static TripPageResponse page(TripPage page) {
    List<TripCardResponse> items = page.items().stream().map(TripResponses::card).toList();
    return new TripPageResponse(items, page.page(), page.size(), page.total());
  }

  static TripCardResponse card(TripSummary s) {
    return new TripCardResponse(
        s.id(),
        s.name(),
        s.status().name(),
        s.startDate(),
        s.endDate(),
        s.destinations().stream().map(DestinationResponse::of).toList(),
        s.activityCount(),
        s.budgetVnd(),
        s.myRole().name(),
        PhotoResponse.of(s.cover()),
        s.updatedAt());
  }

  static MemberResponse member(Person person, String role) {
    return new MemberResponse(
        person.userId(), role, person.displayName(), person.username(), person.avatarUrl());
  }

  static InvitationResponse invitation(Invitation i, Person invitee) {
    return new InvitationResponse(
        i.id(),
        i.userId(),
        i.role().name(),
        i.status().name(),
        i.createdAt(),
        member(invitee, i.role().name()));
  }
}
