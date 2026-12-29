package vt.voyager.place_service.application.port.inbound;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.place_service.application.dto.PreparedUploads;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PhotoFile;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** {@link #prepare} chạy ngoài giao dịch; mọi phương thức ghi phải được gọi trong một giao dịch. */
public interface ReviewPhotoPort {
  PreparedUploads prepare(UserId owner, List<PhotoFile> files);

  void store(PreparedUploads uploads);

  List<ReviewPhoto> of(ReviewId reviewId);

  /** Ảnh người khác được thấy, theo đánh giá; đánh giá không có ảnh thì vắng. */
  Map<ReviewId, List<ReviewPhoto>> shownOf(List<ReviewId> reviewIds);

  /** Kết quả lặp, tới muộn hay ảnh không còn đều an toàn. */
  void ready(PhotoId id, UUID assetId, Integer width, Integer height);

  void failed(PhotoId id, PhotoError error);

  /** Dọn một lô ảnh dở; true khi còn việc. */
  boolean cleanUp();
}
