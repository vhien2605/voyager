package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.PhotoStatus;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class JdbcReviewPhotoRepository implements ReviewPhotoRepository {
  private static final String SELECT =
      "select id, owner_id, review_id, position, status, object_key, asset_id, width, height,"
          + " error, created_at, processing_at from review_photos";

  private final JdbcClient jdbc;

  @Override
  public Optional<ReviewPhoto> findById(PhotoId id) {
    return jdbc.sql(SELECT + " where id = ?")
        .param(id.value())
        .query(JdbcReviewPhotoRepository::row)
        .optional();
  }

  @Override
  public List<ReviewPhoto> findByReview(ReviewId reviewId) {
    return jdbc.sql(SELECT + " where review_id = ? order by position")
        .param(reviewId.value())
        .query(JdbcReviewPhotoRepository::row)
        .list();
  }

  @Override
  public List<ReviewPhoto> findShown(List<ReviewId> reviewIds) {
    return jdbc.sql(
            SELECT
                + " where review_id = any(?) and status in ('PROCESSING', 'READY')"
                + " order by position")
        .param(reviewIds.stream().map(ReviewId::value).toArray(UUID[]::new))
        .query(JdbcReviewPhotoRepository::row)
        .list();
  }

  @Override
  public Optional<ReviewPhoto> lock(PhotoId id) {
    LockTimeout.apply(jdbc);
    return jdbc.sql(SELECT + " where id = ? for update")
        .param(id.value())
        .query(JdbcReviewPhotoRepository::row)
        .optional();
  }

  @Override
  public List<ReviewPhoto> lockForReview(ReviewId reviewId, List<PhotoId> ids) {
    LockTimeout.apply(jdbc);
    return jdbc.sql(SELECT + " where review_id = ? or id = any(?) order by id for update")
        .params(reviewId.value(), ids.stream().map(PhotoId::value).toArray(UUID[]::new))
        .query(JdbcReviewPhotoRepository::row)
        .list();
  }

  @Override
  public List<ReviewPhoto> lockStale(Instant uploadingBefore, Instant processingBefore, int limit) {
    return jdbc.sql(
            SELECT
                + " where (status = 'UPLOADING' and created_at <= ?)"
                + " or (status = 'PROCESSING' and processing_at < ?)"
                + " limit ? for update skip locked")
        .params(at(uploadingBefore), at(processingBefore), limit)
        .query(JdbcReviewPhotoRepository::row)
        .list();
  }

  @Override
  public void add(ReviewPhoto photo) {
    jdbc.sql(
            "insert into review_photos (id, owner_id, status, object_key, created_at)"
                + " values (?, ?, ?, ?, ?)")
        .params(
            photo.id().value(),
            photo.ownerId().value(),
            photo.status().name(),
            photo.objectKey(),
            at(photo.createdAt()))
        .update();
  }

  @Override
  public void save(ReviewPhoto photo) {
    jdbc.sql(
            "update review_photos set review_id = :review, position = :position, status = :status,"
                + " asset_id = :asset, width = :width, height = :height, error = :error,"
                + " processing_at = :processing where id = :id")
        .param("review", photo.reviewId() == null ? null : photo.reviewId().value())
        .param("position", photo.position())
        .param("status", photo.status().name())
        .param("asset", photo.assetId())
        .param("width", photo.width())
        .param("height", photo.height())
        .param("error", photo.error() == null ? null : photo.error().name())
        .param("processing", at(photo.processingAt()))
        .param("id", photo.id().value())
        .update();
  }

  @Override
  public void delete(PhotoId id) {
    jdbc.sql("delete from review_photos where id = ?").param(id.value()).update();
  }

  private static ReviewPhoto row(ResultSet rs, int number) throws SQLException {
    var review = rs.getObject("review_id", UUID.class);
    String error = rs.getString("error");
    return new ReviewPhoto(
        new PhotoId(rs.getObject("id", UUID.class)),
        new UserId(rs.getObject("owner_id", UUID.class)),
        review == null ? null : new ReviewId(review),
        rs.getObject("position", Integer.class),
        PhotoStatus.valueOf(rs.getString("status")),
        rs.getString("object_key"),
        rs.getObject("asset_id", UUID.class),
        rs.getObject("width", Integer.class),
        rs.getObject("height", Integer.class),
        error == null ? null : PhotoError.valueOf(error),
        instant(rs, "created_at"),
        instant(rs, "processing_at"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    var value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
