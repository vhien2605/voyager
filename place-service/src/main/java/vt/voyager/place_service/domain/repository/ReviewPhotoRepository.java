package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.ReviewId;

public interface ReviewPhotoRepository {
  Optional<ReviewPhoto> findById(PhotoId id);

  /** Theo thứ tự hiện ra. */
  List<ReviewPhoto> findByReview(ReviewId reviewId);

  /**
   * Ảnh người khác được thấy (đang xử lý hoặc đã xong) của nhiều đánh giá, theo thứ tự hiện ra trong
   * từng đánh giá.
   */
  List<ReviewPhoto> findShown(List<ReviewId> reviewIds);

  Optional<ReviewPhoto> lock(PhotoId id);

  /** Khoá ảnh của đánh giá cùng các ảnh đã nêu, theo mã tăng dần. */
  List<ReviewPhoto> lockForReview(ReviewId reviewId, List<PhotoId> ids);

  /**
   * Khoá một lô ảnh dở: chưa dùng tạo trước {@code uploadingBefore}, hoặc chờ xử lý từ trước {@code
   * processingBefore}; bỏ qua dòng người khác đang giữ.
   */
  List<ReviewPhoto> lockStale(Instant uploadingBefore, Instant processingBefore, int limit);

  void add(ReviewPhoto photo);

  void save(ReviewPhoto photo);

  void delete(PhotoId id);
}
