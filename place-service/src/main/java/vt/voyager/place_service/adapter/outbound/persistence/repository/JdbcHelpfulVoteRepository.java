package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.HelpfulVote;
import vt.voyager.place_service.domain.repository.HelpfulVoteRepository;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class JdbcHelpfulVoteRepository implements HelpfulVoteRepository {
  private static final String SELECT =
      "select review_id, voter_id, useful, hidden from review_helpful";

  private final JdbcClient jdbc;

  @Override
  public Optional<HelpfulVote> find(ReviewId reviewId, UserId voterId) {
    return jdbc.sql(SELECT + " where review_id = ? and voter_id = ?")
        .params(reviewId.value(), voterId.value())
        .query(JdbcHelpfulVoteRepository::row)
        .optional();
  }

  @Override
  public List<HelpfulVote> findByVoter(UserId voterId, Collection<ReviewId> reviewIds) {
    return jdbc.sql(SELECT + " where voter_id = ? and review_id = any(?)")
        .params(voterId.value(), reviewIds.stream().map(ReviewId::value).toArray(UUID[]::new))
        .query(JdbcHelpfulVoteRepository::row)
        .list();
  }

  @Override
  public List<HelpfulVote> lockByVoter(UserId voterId) {
    LockTimeout.apply(jdbc);
    return jdbc.sql(SELECT + " where voter_id = ? order by review_id for update")
        .param(voterId.value())
        .query(JdbcHelpfulVoteRepository::row)
        .list();
  }

  @Override
  public void add(HelpfulVote vote) {
    jdbc.sql(
            "insert into review_helpful (review_id, voter_id, useful, hidden) values (?, ?, ?, ?)")
        .params(
            vote.reviewId().value(), vote.voterId().value(), vote.choice() == HelpfulChoice.YES, vote.hidden())
        .update();
  }

  @Override
  public void save(HelpfulVote vote) {
    jdbc.sql(
            "update review_helpful set useful = ?, hidden = ? where review_id = ? and voter_id = ?")
        .params(
            vote.choice() == HelpfulChoice.YES,
            vote.hidden(),
            vote.reviewId().value(),
            vote.voterId().value())
        .update();
  }

  @Override
  public void delete(HelpfulVote vote) {
    jdbc.sql("delete from review_helpful where review_id = ? and voter_id = ?")
        .params(vote.reviewId().value(), vote.voterId().value())
        .update();
  }

  private static HelpfulVote row(ResultSet rs, int number) throws SQLException {
    return new HelpfulVote(
        new ReviewId(rs.getObject("review_id", UUID.class)),
        new UserId(rs.getObject("voter_id", UUID.class)),
        rs.getBoolean("useful"),
        rs.getBoolean("hidden"));
  }
}
