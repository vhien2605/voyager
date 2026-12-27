package vt.voyager.trip_service.domain.aggregate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.exception.ForbiddenException;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.StaleRevisionException;
import vt.voyager.trip_service.domain.exception.TripNotFoundException;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.TripAction;
import vt.voyager.trip_service.domain.value.TripDetails;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripPolicy;
import vt.voyager.trip_service.domain.value.TripRole;
import vt.voyager.trip_service.domain.value.TripStatus;

/**
 * Aggregate root của một chuyến đi: thông tin, trạng thái, Revision, điểm đến và thành viên.
 * Invariant: đúng một OWNER (RULE-01); tối đa 20 điểm đến, không trùng (RULE-16, RULE-19).
 */
public final class Trip {
  public static final int MAX_DESTINATIONS = 20;
  /** RULE-15: thành viên cộng lời mời chờ. */
  public static final int MAX_MEMBERS = 20;

  private final UUID id;
  private TripDetails details;
  private TripStatus status;
  private final long revision;
  private List<DestinationRef> destinations;
  private final List<TripMember> members;
  private final UUID createdBy;
  private final Instant createdAt;
  private final Instant updatedAt;

  private Trip(
      UUID id,
      TripDetails details,
      TripStatus status,
      long revision,
      List<DestinationRef> destinations,
      List<TripMember> members,
      UUID createdBy,
      Instant createdAt,
      Instant updatedAt) {
    this.id = id;
    this.details = details;
    this.status = status;
    this.revision = revision;
    this.destinations = List.copyOf(destinations);
    this.members = new ArrayList<>(members);
    this.createdBy = createdBy;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  /** Trip mới: {@code DRAFT}, Revision 1, người tạo là OWNER duy nhất. */
  public static Trip create(
      UUID id, UUID owner, TripDetails details, List<DestinationRef> destinations, Instant now) {
    checkDestinations(destinations);
    return new Trip(
        id,
        details,
        TripStatus.DRAFT,
        1,
        destinations,
        List.of(new TripMember(owner, TripRole.OWNER, now)),
        owner,
        now,
        now);
  }

  /** Dựng lại từ dữ liệu đã lưu. */
  public static Trip restore(
      UUID id,
      TripDetails details,
      TripStatus status,
      long revision,
      List<DestinationRef> destinations,
      List<TripMember> members,
      UUID createdBy,
      Instant createdAt,
      Instant updatedAt) {
    return new Trip(
        id, details, status, revision, destinations, members, createdBy, createdAt, updatedAt);
  }

  /** RULE-16, RULE-19: tối đa 20 điểm đến, mỗi (kind, code) một lần. */
  public static void checkDestinations(List<DestinationRef> destinations) {
    for (int i = 0; i < destinations.size(); i++) {
      for (int j = 0; j < i; j++) {
        if (destinations.get(i).sameAs(destinations.get(j))) {
          throw RuleViolationException.unprocessable("DUPLICATE_DESTINATION");
        }
      }
    }
    if (destinations.size() > MAX_DESTINATIONS) {
      throw RuleViolationException.unprocessable("LIMIT_EXCEEDED");
    }
  }

  public Optional<TripRole> roleOf(UUID user) {
    return members.stream().filter(m -> m.userId().equals(user)).map(TripMember::role).findFirst();
  }

  /**
   * Kiểm quyền theo RULE-02 (ADR-033): người ngoài nhận {@link TripNotFoundException} để không lộ
   * Trip; thành viên thiếu quyền nhận {@link ForbiddenException}.
   */
  public TripRole require(UUID user, TripAction action) {
    TripRole role = roleOf(user).orElseThrow(TripNotFoundException::new);
    if (!TripPolicy.allows(role, action)) {
      throw new ForbiddenException();
    }
    return role;
  }

  /** RULE-17: {@code If-Match} phải bằng Revision hiện tại. */
  public void checkRevision(long expected) {
    if (expected != revision) {
      throw new StaleRevisionException(revision);
    }
  }

  /** FR-004: thay toàn bộ thông tin (trừ điểm đến) khi Trip còn sửa được. */
  public void update(TripDetails newDetails) {
    requireEditable();
    this.details = newDetails;
  }

  /** FR-002: thay danh sách điểm đến theo thứ tự (RULE-16, RULE-19). */
  public void replaceDestinations(List<DestinationRef> newDestinations) {
    requireEditable();
    checkDestinations(newDestinations);
    this.destinations = List.copyOf(newDestinations);
  }

  /** RULE-06: chỉ xoá Trip nháp hoặc đã huỷ. */
  public void requireDeletable() {
    if (!status.deletable()) {
      throw RuleViolationException.conflict("NOT_DELETABLE");
    }
  }

  /**
   * FR-005: chuyển trạng thái do OWNER chọn theo bảng của {@link TripStatus}. Xác nhận cần ngày và
   * ít nhất một Activity đã xếp ngày (RULE-04); thiếu gì thì liệt kê trong {@code missing}.
   */
  public void changeStatus(TripStatus target, boolean hasScheduledActivity) {
    if (!status.canTransition(target)) {
      throw RuleViolationException.conflict("INVALID_TRANSITION");
    }
    if (target == TripStatus.CONFIRMED) {
      var missing = new ArrayList<String>();
      if (!details.hasDates()) {
        missing.add("DATES");
      }
      if (!hasScheduledActivity) {
        missing.add("SCHEDULED_ACTIVITY");
      }
      if (!missing.isEmpty()) {
        throw new RuleViolationException(
            RuleViolationException.Kind.CONFLICT,
            "CONFIRM_REQUIREMENTS",
            Map.of("missing", List.copyOf(missing)));
      }
    }
    this.status = target;
  }

  /** Vai trò được giao qua lời mời hay đổi vai trò: chỉ EDITOR hoặc VIEWER. */
  public static void requireMemberRole(TripRole role) {
    if (role != TripRole.EDITOR && role != TripRole.VIEWER) {
      throw new InvalidInputException("role", "INVALID");
    }
  }

  /** RULE-15: thành viên cộng {@code pending} lời mời chờ cộng {@code adding} không quá 20. */
  public void checkCapacity(int pending, int adding) {
    if (members.size() + pending + adding > MAX_MEMBERS) {
      throw RuleViolationException.unprocessable("LIMIT_EXCEEDED");
    }
  }

  /** Chấp nhận lời mời: thêm thành viên nếu còn chỗ. */
  public TripMember addMember(UUID user, TripRole role, Instant now) {
    requireMemberRole(role);
    if (roleOf(user).isPresent()) {
      throw RuleViolationException.unprocessable("ALREADY_MEMBER");
    }
    checkCapacity(0, 1);
    var member = new TripMember(user, role, now);
    members.add(member);
    return member;
  }

  /** OWNER cố định (RULE-01); chỉ đổi giữa EDITOR và VIEWER. */
  public void changeRole(UUID user, TripRole role) {
    requireMemberRole(role);
    int at = indexOf(user);
    var member = members.get(at);
    if (member.role() == TripRole.OWNER) {
      throw RuleViolationException.conflict("OWNER_ROLE_FIXED");
    }
    members.set(at, new TripMember(user, role, member.joinedAt()));
  }

  /** Rời hoặc bị bỏ khỏi Trip; OWNER không rời được (RULE-01). */
  public void removeMember(UUID user) {
    int at = indexOf(user);
    if (members.get(at).role() == TripRole.OWNER) {
      throw RuleViolationException.conflict("OWNER_CANNOT_LEAVE");
    }
    members.remove(at);
  }

  private int indexOf(UUID user) {
    for (int i = 0; i < members.size(); i++) {
      if (members.get(i).userId().equals(user)) {
        return i;
      }
    }
    throw new NotFoundException("MEMBER_NOT_FOUND");
  }

  /** OWNER duy nhất của Trip. */
  public UUID owner() {
    return members.stream()
        .filter(m -> m.role() == TripRole.OWNER)
        .map(TripMember::userId)
        .findFirst()
        .orElse(createdBy);
  }

  /** RULE-05: Trip ở trạng thái cuối thì chỉ đọc. */
  public void requireEditable() {
    if (!status.editable()) {
      throw RuleViolationException.conflict("TRIP_READ_ONLY");
    }
  }

  public UUID id() {
    return id;
  }

  public TripDetails details() {
    return details;
  }

  public TripStatus status() {
    return status;
  }

  public long revision() {
    return revision;
  }

  public List<DestinationRef> destinations() {
    return destinations;
  }

  public List<TripMember> members() {
    return List.copyOf(members);
  }

  public UUID createdBy() {
    return createdBy;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant updatedAt() {
    return updatedAt;
  }
}
