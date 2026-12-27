package vt.voyager.trip_service.application.usecase;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vt.voyager.trip_service.application.dto.MemberView;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.port.UserDirectory;
import vt.voyager.trip_service.domain.repository.MembershipRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.value.Person;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;

/** Đổi vai trò, bỏ thành viên và rời Trip (FR-007, RULE-01, RULE-02). */
public class MembershipUseCase {
  private final TripRepository trips;
  private final MembershipRepository memberships;
  private final UserDirectory users;
  private final TransactionRunner tx;

  public MembershipUseCase(
      TripRepository trips,
      MembershipRepository memberships,
      UserDirectory users,
      TransactionRunner tx) {
    this.trips = trips;
    this.memberships = memberships;
    this.users = users;
    this.tx = tx;
  }

  /** OWNER đổi vai trò; trả danh sách thành viên mới. */
  public List<MemberView> changeRole(UUID user, UUID tripId, UUID memberId, TripRole role) {
    List<TripMember> members =
        tx.inTransaction(
            () -> {
              Trip trip = lockAndLoad(tripId);
              trip.require(user, TripAction.MANAGE_MEMBERS);
              trip.changeRole(memberId, role);
              memberships.updateRole(tripId, memberId, role);
              return trip.members();
            });
    Map<UUID, Person> people =
        users.summaries(members.stream().map(TripMember::userId).collect(Collectors.toSet()));
    return members.stream()
        .map(m -> new MemberView(m, people.getOrDefault(m.userId(), Person.unknown(m.userId()))))
        .toList();
  }

  /**
   * Chính mình là rời Trip (mọi thành viên trừ OWNER, 409 {@code OWNER_CANNOT_LEAVE}); người khác
   * là OWNER bỏ thành viên.
   */
  public void remove(UUID user, UUID tripId, UUID memberId) {
    tx.inTransaction(
        () -> {
          Trip trip = lockAndLoad(tripId);
          if (memberId.equals(user)) {
            trip.roleOf(user).orElseThrow(TripNotFoundException::new);
          } else {
            trip.require(user, TripAction.MANAGE_MEMBERS);
          }
          trip.removeMember(memberId);
          memberships.removeMember(tripId, memberId);
          return null;
        });
  }

  private Trip lockAndLoad(UUID tripId) {
    if (!memberships.lockTrip(tripId)) {
      throw new TripNotFoundException();
    }
    return trips.find(tripId).orElseThrow(TripNotFoundException::new);
  }
}
