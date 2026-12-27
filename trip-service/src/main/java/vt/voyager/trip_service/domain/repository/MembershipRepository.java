package vt.voyager.trip_service.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;

/**
 * Thành viên và lời mời của Trip (ADR-034). Thay đổi thành viên không tăng Revision của Trip: các
 * lệnh này khoá dòng Trip bằng {@link #lockTrip} để giới hạn 20 đúng khi chạy đồng thời.
 */
public interface MembershipRepository {
  /** Khoá dòng Trip tới hết transaction; Trip không còn thì trả {@code false}. */
  boolean lockTrip(UUID tripId);

  void addMember(UUID tripId, TripMember member);

  void updateRole(UUID tripId, UUID userId, TripRole role);

  void removeMember(UUID tripId, UUID userId);

  /** Lời mời {@code PENDING} của một Trip, cũ trước. */
  List<Invitation> pendingOf(UUID tripId);

  /** Lời mời {@code PENDING} gửi tới một User, mới trước. */
  List<Invitation> pendingFor(UUID userId);

  /** Đọc và khoá dòng lời mời tới hết transaction. */
  Optional<Invitation> lock(UUID invitationId);

  void insert(Invitation invitation);

  /** Ghi trạng thái và {@code respondedAt}. */
  void update(Invitation invitation);
}
