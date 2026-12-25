package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.domain.repository.PlacePhotoRepository;
import vt.voyager.place_service.domain.value.PhotoImportOutcome;
import vt.voyager.place_service.domain.value.PhotoImportTask;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * Mỗi ảnh một transaction: khoá dòng bằng {@code FOR UPDATE SKIP LOCKED}, xử lý trong lúc giữ khoá,
 * rồi ghi kết quả (03-design.md). Hai lượt chạy cùng lúc không bao giờ lấy cùng một ảnh (EC-014).
 */
@Repository
public class JdbcPlacePhotoRepository implements PlacePhotoRepository {
  static final int MAX_ATTEMPTS = 5;
  static final int MAX_ERROR = 500;

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  public JdbcPlacePhotoRepository(JdbcClient jdbc, TransactionTemplate tx) {
    this.jdbc = jdbc;
    this.tx = tx;
  }

  @Override
  public UUID processNext(Set<UUID> skip, Function<PhotoImportTask, PhotoImportOutcome> work) {
    return tx.execute(
        status -> {
          var params = new LinkedHashMap<String, Object>();
          params.put("maxAttempts", MAX_ATTEMPTS);
          String notDone = "";
          if (!skip.isEmpty()) {
            notDone = " and id not in (:skip)";
            params.put("skip", skip);
          }
          var task =
              jdbc.sql(
                      "select id, place_id, status, thumb_source_url, display_source_url, thumb_key,"
                          + " display_key from place_photos"
                          + " where ((status in ('PENDING', 'FAILED') and attempts < :maxAttempts)"
                          + " or (status = 'REMOVED' and (thumb_key is not null or display_key is not null)))"
                          + notDone
                          + " order by updated_at, id limit 1 for update skip locked")
                  .params(params)
                  .query(
                      (rs, n) ->
                          new PhotoImportTask(
                              rs.getObject("id", UUID.class),
                              new PlaceId(rs.getObject("place_id", UUID.class)),
                              "REMOVED".equals(rs.getString("status")),
                              URI.create(rs.getString("thumb_source_url")),
                              URI.create(rs.getString("display_source_url")),
                              rs.getString("thumb_key"),
                              rs.getString("display_key")))
                  .optional();
          if (task.isEmpty()) {
            return null;
          }
          UUID id = task.get().photoId();
          record(id, work.apply(task.get()));
          return id;
        });
  }

  private void record(UUID id, PhotoImportOutcome outcome) {
    switch (outcome) {
      case PhotoImportOutcome.Stored stored ->
          jdbc.sql(
                  "update place_photos set status = 'STORED', thumb_key = ?, display_key = ?,"
                      + " last_error = null, updated_at = now() where id = ?")
              .params(stored.thumbKey(), stored.displayKey(), id)
              .update();
      case PhotoImportOutcome.Failed failed ->
          jdbc.sql(
                  "update place_photos set status = 'FAILED', attempts = attempts + 1,"
                      + " last_error = ?, updated_at = now() where id = ?")
              .params(truncate(failed.reason()), id)
              .update();
      case PhotoImportOutcome.Cleared cleared ->
          jdbc.sql(
                  "update place_photos set thumb_key = null, display_key = null,"
                      + " last_error = null, updated_at = now() where id = ?")
              .param(id)
              .update();
      case PhotoImportOutcome.ClearFailed failed ->
          jdbc.sql("update place_photos set last_error = ?, updated_at = now() where id = ?")
              .params(truncate(failed.reason()), id)
              .update();
    }
  }

  private static String truncate(String reason) {
    String text = reason == null || reason.isBlank() ? "Lỗi không rõ" : reason;
    return text.length() <= MAX_ERROR ? text : text.substring(0, MAX_ERROR);
  }
}
