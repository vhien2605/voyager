package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import vt.voyager.trip_service.application.dto.InvitationForMe;
import vt.voyager.trip_service.application.dto.InvitationView;
import vt.voyager.trip_service.application.dto.TripView;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.port.SocialGraph;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.port.UserDirectory;
import vt.voyager.trip_service.domain.repository.MembershipRepository;
import vt.voyager.trip_service.domain.repository.TripRepository;
import vt.voyager.trip_service.domain.value.Circle;
import vt.voyager.trip_service.domain.value.Person;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;

/**
 * Trip Invitation (FR-007, ADR-034): mời bạn bè, huỷ, xem lời mời của mình, chấp nhận, từ chối.
 * Quan hệ xã hội đọc ngoài transaction; giới hạn 20 kiểm trong transaction đã khoá dòng Trip.
 */
public class InvitationUseCase {
  private final TripRepository trips;
  private final MembershipRepository memberships;
  private final SocialGraph social;
  private final UserDirectory users;
  private final TripUseCase tripViews;
  private final TransactionRunner tx;
  private final Clock clock;

  public InvitationUseCase(
      TripRepository trips,
      MembershipRepository memberships,
      SocialGraph social,
      UserDirectory users,
      TripUseCase tripViews,
      TransactionRunner tx,
      Clock clock) {
    this.trips = trips;
    this.memberships = memberships;
    this.social = social;
    this.users = users;
    this.tripViews = tripViews;
    this.tx = tx;
    this.clock = clock;
  }

  /** Bạn bè của OWNER chưa ở trong Trip và chưa có lời mời chờ, theo tên. */
  public List<Person> invitable(UUID user, UUID tripId) {
    Trip trip = load(tripId);
    trip.require(user, TripAction.MANAGE_MEMBERS);
    Circle circle = social.circle(user);
    Set<UUID> taken = taken(trip, memberships.pendingOf(tripId));
    Set<UUID> ids =
        circle.friendIds().stream()
            .filter(circle::invitable)
            .filter(id -> !taken.contains(id))
            .collect(Collectors.toSet());
    Map<UUID, Person> people = users.summaries(ids);
    return ids.stream()
        .map(id -> people.getOrDefault(id, Person.unknown(id)))
        .sorted(
            Comparator.comparing(
                    Person::displayName, Comparator.nullsLast(Comparator.<String>naturalOrder()))
                .thenComparing(Person::userId))
        .toList();
  }

  /**
   * Mời {@code userIds} (đã kiểm 1–20, không trùng) với cùng vai trò. Một người không mời được thì
   * không lời mời nào được tạo.
   */
  public List<InvitationView> invite(UUID user, UUID tripId, List<UUID> userIds, TripRole role) {
    Trip.requireMemberRole(role);
    Trip trip = load(tripId);
    trip.require(user, TripAction.MANAGE_MEMBERS);
    trip.requireEditable();
    Circle circle = social.circle(user);
    var refused =
        userIds.stream().filter(id -> !circle.invitable(id)).sorted().map(UUID::toString).toList();
    if (!refused.isEmpty()) {
      // RULE-14: không nói người đó không phải bạn hay đã Block.
      throw new RuleViolationException(
          RuleViolationException.Kind.UNPROCESSABLE, "NOT_INVITABLE", Map.of("userIds", refused));
    }
    Instant now = clock.instant();
    List<Invitation> created =
        tx.inTransaction(
            () -> {
              Trip locked = lockAndLoad(tripId);
              locked.require(user, TripAction.MANAGE_MEMBERS);
              locked.requireEditable();
              var pending = memberships.pendingOf(tripId);
              Set<UUID> taken = taken(locked, pending);
              if (userIds.stream().anyMatch(taken::contains)) {
                throw RuleViolationException.unprocessable("ALREADY_MEMBER");
              }
              locked.checkCapacity(pending.size(), userIds.size());
              var list =
                  userIds.stream()
                      .map(id -> Invitation.create(UUID.randomUUID(), tripId, id, role, user, now))
                      .toList();
              list.forEach(memberships::insert);
              return list;
            });
    Map<UUID, Person> people = users.summaries(Set.copyOf(userIds));
    return created.stream()
        .map(i -> new InvitationView(i, people.getOrDefault(i.userId(), Person.unknown(i.userId()))))
        .toList();
  }

  public void cancel(UUID user, UUID tripId, UUID invitationId) {
    tx.inTransaction(
        () -> {
          Trip trip = load(tripId);
          trip.require(user, TripAction.MANAGE_MEMBERS);
          Invitation invitation =
              memberships
                  .lock(invitationId)
                  .filter(i -> i.tripId().equals(tripId))
                  .orElseThrow(InvitationUseCase::notFound);
          invitation.cancel(clock.instant());
          memberships.update(invitation);
          return null;
        });
  }

  /** Lời mời chờ của người gọi; Trip đã xoá thì lời mời đã mất theo (EC-006). */
  public List<InvitationForMe> mine(UUID user) {
    var invitations = memberships.pendingFor(user);
    var found =
        invitations.stream()
            .map(i -> trips.find(i.tripId()).map(t -> Map.entry(i, t)))
            .flatMap(java.util.Optional::stream)
            .toList();
    Map<UUID, Person> people =
        users.summaries(found.stream().map(e -> e.getValue().owner()).collect(Collectors.toSet()));
    return found.stream()
        .map(
            e -> {
              Trip trip = e.getValue();
              UUID owner = trip.owner();
              return new InvitationForMe(
                  e.getKey(),
                  trip.id(),
                  trip.details().name(),
                  people.getOrDefault(owner, Person.unknown(owner)));
            })
        .toList();
  }

  /** Khoá lời mời rồi Trip: kiểm {@code PENDING} và còn chỗ, thêm thành viên. */
  public TripView accept(UUID user, UUID invitationId) {
    UUID tripId =
        tx.inTransaction(
            () -> {
              Invitation invitation = mineLocked(user, invitationId);
              Instant now = clock.instant();
              invitation.accept(now);
              Trip trip = lockAndLoad(invitation.tripId());
              TripMember member = trip.addMember(user, invitation.role(), now);
              memberships.addMember(trip.id(), member);
              memberships.update(invitation);
              return trip.id();
            });
    return tripViews.get(user, tripId);
  }

  public void decline(UUID user, UUID invitationId) {
    tx.inTransaction(
        () -> {
          Invitation invitation = mineLocked(user, invitationId);
          invitation.decline(clock.instant());
          memberships.update(invitation);
          return null;
        });
  }

  /** Lời mời của người khác cũng là 404, không lộ là có. */
  private Invitation mineLocked(UUID user, UUID invitationId) {
    return memberships
        .lock(invitationId)
        .filter(i -> i.userId().equals(user))
        .orElseThrow(InvitationUseCase::notFound);
  }

  private Trip lockAndLoad(UUID tripId) {
    if (!memberships.lockTrip(tripId)) {
      throw new TripNotFoundException();
    }
    return load(tripId);
  }

  private static Set<UUID> taken(Trip trip, List<Invitation> pending) {
    var taken = new HashSet<UUID>();
    trip.members().forEach(m -> taken.add(m.userId()));
    pending.forEach(i -> taken.add(i.userId()));
    return taken;
  }

  private static NotFoundException notFound() {
    return new NotFoundException("INVITATION_NOT_FOUND");
  }

  private Trip load(UUID tripId) {
    return trips.find(tripId).orElseThrow(TripNotFoundException::new);
  }
}
