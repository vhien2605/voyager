package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.HashtagDecision;
import vt.voyager.community_service.domain.aggregate.HashtagModeration;
import vt.voyager.community_service.domain.repository.HashtagModerationRepository;

@Repository
@RequiredArgsConstructor
public class HashtagModerationRepositoryImpl implements HashtagModerationRepository {
  private final JdbcClient jdbc;

  @Override
  public HashtagModeration lock(String tag) {
    // Lost update: hai người cùng đổi một thẻ xếp hàng ở dòng này, người sau thấy trạng thái mới
    // nên không ghi nhật ký lần hai. "on conflict" để hai lần tạo đầu tiên không đụng nhau.
    jdbc.sql(
            "insert into hashtag_moderations (tag, hidden) values (:tag, false)"
                + " on conflict do nothing")
        .param("tag", tag)
        .update();
    return HashtagModeration.reconstitute(
        tag,
        jdbc.sql("select hidden from hashtag_moderations where tag = :tag for update")
            .param("tag", tag)
            .query(Boolean.class)
            .single());
  }

  @Override
  public void save(HashtagModeration moderation, HashtagDecision decision) {
    jdbc.sql("update hashtag_moderations set hidden = :hidden where tag = :tag")
        .param("hidden", moderation.hidden())
        .param("tag", moderation.id())
        .update();
    jdbc.sql(
            "insert into hashtag_decisions (id, tag, moderator_id, hidden, decided_at)"
                + " values (:id, :tag, :moderator, :hidden, :at)")
        .param("id", decision.id())
        .param("tag", decision.tag())
        .param("moderator", decision.moderator().value())
        .param("hidden", decision.hidden())
        .param("at", decision.decidedAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public boolean hidden(String tag) {
    return jdbc.sql("select 1 from hashtag_moderations where tag = :tag and hidden")
        .param("tag", tag)
        .query(Integer.class)
        .optional()
        .isPresent();
  }

  @Override
  public Set<String> hiddenTags() {
    return new HashSet<>(
        jdbc.sql("select tag from hashtag_moderations where hidden").query(String.class).list());
  }
}
