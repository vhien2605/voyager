package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.Contributor;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class JdbcContributorRepository implements ContributorRepository {
  private final JdbcClient jdbc;

  @Override
  public Contributor lock(UserId id) {
    LockTimeout.apply(jdbc);
    jdbc.sql("insert into contributors (contributor_id) values (?) on conflict do nothing")
        .param(id.value())
        .update();
    boolean locked =
        jdbc.sql("select locked from contributors where contributor_id = ? for update")
            .param(id.value())
            .query(Boolean.class)
            .single();
    var sends =
        jdbc.sql("select sent_at from review_sends where contributor_id = ?")
            .param(id.value())
            .query((rs, n) -> rs.getTimestamp(1))
            .list()
            .stream()
            .map(Timestamp::toInstant)
            .toList();
    return new Contributor(id, locked, sends);
  }

  @Override
  public Set<UserId> lockedIds() {
    return jdbc.sql("select contributor_id from contributors where locked")
        .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
        .set();
  }

  @Override
  public void save(Contributor contributor) {
    var id = contributor.id().value();
    jdbc.sql("update contributors set locked = ? where contributor_id = ?")
        .params(contributor.locked(), id)
        .update();
    // Tối đa 10 dòng: ghi lại cả danh sách là đủ.
    jdbc.sql("delete from review_sends where contributor_id = ?").param(id).update();
    for (var sent : contributor.sends()) {
      jdbc.sql("insert into review_sends (contributor_id, sent_at) values (?, ?)")
          .params(id, OffsetDateTime.ofInstant(sent, ZoneOffset.UTC))
          .update();
    }
  }
}
