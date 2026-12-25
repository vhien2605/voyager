package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.ContentRemoval;
import vt.voyager.community_service.domain.repository.ContentRemovalRepository;

@Repository
@RequiredArgsConstructor
public class ContentRemovalRepositoryImpl implements ContentRemovalRepository {
  private final JdbcClient jdbc;

  @Override
  public void add(ContentRemoval removal) {
    // Chỉ thêm dòng; không trùng vì người gọi đã khoá nội dung bị gỡ.
    jdbc.sql(
            "insert into content_removals (id, moderator_id, author_id, content_kind, content_id,"
                + " content_at, removed_at)"
                + " values (:id, :moderator, :author, :kind, :content, :written, :removed)")
        .param("id", removal.id().value())
        .param("moderator", removal.moderator().value())
        .param("author", removal.author().value())
        .param("kind", removal.kind().name())
        .param("content", removal.contentId())
        .param("written", removal.contentAt().atOffset(ZoneOffset.UTC))
        .param("removed", removal.removedAt().atOffset(ZoneOffset.UTC))
        .update();
  }
}
