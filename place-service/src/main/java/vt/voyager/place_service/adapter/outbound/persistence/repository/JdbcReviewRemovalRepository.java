package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.ReviewRemoval;
import vt.voyager.place_service.domain.repository.ReviewRemovalRepository;

@Repository
@RequiredArgsConstructor
public class JdbcReviewRemovalRepository implements ReviewRemovalRepository {
  private final JdbcClient jdbc;

  @Override
  public void add(ReviewRemoval removal) {
    jdbc.sql(
            "insert into review_removals (id, review_id, place_id, moderator_id, author_id,"
                + " removed_at) values (?, ?, ?, ?, ?, ?)")
        .params(
            removal.id(),
            removal.reviewId().value(),
            removal.placeId().value(),
            removal.moderator().value(),
            removal.author().value(),
            removal.removedAt().atOffset(ZoneOffset.UTC))
        .update();
  }
}
