package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PostQuotaRepositoryImpl implements PostQuotaRepository {
  private final JdbcClient jdbc;

  @Override
  public PostQuota lock(UserId author) {
    // Đăng song song đều thấy còn lượt (write skew): khoá tư vấn theo người, nhả khi giao dịch xong.
    // Chưa có dòng nào để khoá, và Spring không có sẵn loại khoá này của PostgreSQL.
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
        .param("key", "post:" + author.value())
        .query()
        .singleRow();
    var sends =
        jdbc.sql("select sent_at from post_sends where author_id = :author")
            .param("author", author.value())
            .query((rs, row) -> rs.getObject("sent_at", OffsetDateTime.class).toInstant())
            .list();
    return PostQuota.reconstitute(author, sends);
  }

  @Override
  public void save(PostQuota quota, PostId post) {
    // Vượt 50 lượt (write skew): sổ được đọc và ghi dưới khoá người của lock().
    for (var at : quota.added()) {
      jdbc.sql("insert into post_sends (author_id, sent_at, post_id) values (:author, :at, :post)")
          .param("author", quota.id().value())
          .param("at", at.atOffset(ZoneOffset.UTC))
          .param("post", post.value())
          .update();
    }
    if (quota.givenBack()) {
      jdbc.sql("delete from post_sends where author_id = :author and post_id = :post")
          .param("author", quota.id().value())
          .param("post", post.value())
          .update();
    }
  }

  @Override
  public void removeOld(Instant before) {
    jdbc.sql("delete from post_sends where sent_at < :before")
        .param("before", before.atOffset(ZoneOffset.UTC))
        .update();
  }
}
