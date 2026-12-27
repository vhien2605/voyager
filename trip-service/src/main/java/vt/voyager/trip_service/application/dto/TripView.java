package vt.voyager.trip_service.application.dto;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.value.Person;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripRole;

/**
 * Một Trip như người xem thấy: vai trò của họ, các số tính từ lịch trình, tên và ảnh của thành viên
 * (thiếu khi user-service lỗi) và lời mời chờ ({@code null} nếu người xem không phải OWNER).
 */
public record TripView(
    Trip trip,
    TripRole viewerRole,
    TripExtras extras,
    Map<UUID, Person> people,
    List<Invitation> pendingInvitations) {
  public TripView {
    people = Map.copyOf(people);
  }

  public TripView(Trip trip, TripRole viewerRole, TripExtras extras) {
    this(trip, viewerRole, extras, Map.of(), null);
  }

  public Person person(UUID user) {
    return people.getOrDefault(user, Person.unknown(user));
  }
}
