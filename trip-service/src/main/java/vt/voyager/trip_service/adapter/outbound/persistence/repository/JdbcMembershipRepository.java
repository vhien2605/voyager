package vt.voyager.trip_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.trip_service.domain.aggregate.Invitation;
import vt.voyager.trip_service.domain.repository.MembershipRepository;
import vt.voyager.trip_service.domain.value.TripMember;
import vt.voyager.trip_service.domain.value.TripRole;

/** Bảng {@code trip_members} và {@code trip_invitations} (ADR-034). */
@Repository
public class JdbcMembershipRepository implements MembershipRepository {
  private static final String INVITATION =
      "select id, trip_id, user_id, role, status, invited_by, created_at, responded_at"
          + " from trip_invitations ";

  private final JdbcClient jdbc;

  public JdbcMembershipRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean lockTrip(UUID tripId) {
    return jdbc.sql("select id from trips where id = ? for update")
        .param(tripId)
        .query(UUID.class)
        .optional()
        .isPresent();
  }

  @Override
  public void addMember(UUID tripId, TripMember member) {
    jdbc.sql("insert into trip_members (trip_id, user_id, role, joined_at) values (?, ?, ?, ?)")
        .param(tripId)
        .param(member.userId())
        .param(member.role().name())
        .param(time(member.joinedAt()))
        .update();
  }

  @Override
  public void updateRole(UUID tripId, UUID userId, TripRole role) {
    jdbc.sql("update trip_members set role = ? where trip_id = ? and user_id = ?")
        .param(role.name())
        .param(tripId)
        .param(userId)
        .update();
  }

  @Override
  public void removeMember(UUID tripId, UUID userId) {
    jdbc.sql("delete from trip_members where trip_id = ? and user_id = ?")
        .param(tripId)
        .param(userId)
        .update();
  }

  @Override
  public List<Invitation> pendingOf(UUID tripId) {
    return jdbc.sql(INVITATION + "where trip_id = ? and status = 'PENDING' order by created_at, id")
        .param(tripId)
        .query((rs, n) -> invitation(rs))
        .list();
  }

  @Override
  public List<Invitation> pendingFor(UUID userId) {
    return jdbc.sql(
            INVITATION + "where user_id = ? and status = 'PENDING' order by created_at desc, id")
        .param(userId)
        .query((rs, n) -> invitation(rs))
        .list();
  }

  @Override
  public Optional<Invitation> lock(UUID invitationId) {
    return jdbc.sql(INVITATION + "where id = ? for update")
        .param(invitationId)
        .query((rs, n) -> invitation(rs))
        .optional();
  }

  @Override
  public void insert(Invitation i) {
    jdbc.sql(
            """
            insert into trip_invitations (id, trip_id, user_id, role, status, invited_by,
              created_at, responded_at)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """)
        .param(i.id())
        .param(i.tripId())
        .param(i.userId())
        .param(i.role().name())
        .param(i.status().name())
        .param(i.invitedBy())
        .param(time(i.createdAt()))
        .param(i.respondedAt() == null ? null : time(i.respondedAt()))
        .update();
  }

  @Override
  public void update(Invitation i) {
    jdbc.sql("update trip_invitations set status = ?, responded_at = ? where id = ?")
        .param(i.status().name())
        .param(i.respondedAt() == null ? null : time(i.respondedAt()))
        .param(i.id())
        .update();
  }

  private static Invitation invitation(ResultSet rs) throws SQLException {
    var responded = rs.getObject("responded_at", OffsetDateTime.class);
    return Invitation.restore(
        rs.getObject("id", UUID.class),
        rs.getObject("trip_id", UUID.class),
        rs.getObject("user_id", UUID.class),
        TripRole.valueOf(rs.getString("role")),
        Invitation.Status.valueOf(rs.getString("status")),
        rs.getObject("invited_by", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        responded == null ? null : responded.toInstant());
  }

  private static OffsetDateTime time(java.time.Instant instant) {
    return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }
}
