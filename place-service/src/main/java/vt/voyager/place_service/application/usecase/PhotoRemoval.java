package vt.voyager.place_service.application.usecase;

import java.util.Collection;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.event.MediaDeleteRequested;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;

/** Bỏ ảnh đã khoá: xoá dòng, và nhờ xoá file đã xử lý xong trong cùng giao dịch (FR-014). */
final class PhotoRemoval {
  private PhotoRemoval() {}

  static void remove(
      ReviewPhotoRepository photos, EventPublisherPort events, Collection<ReviewPhoto> locked) {
    for (var photo : locked) {
      photos.delete(photo.id());
      // Ảnh còn đang xử lý chưa có file; kết quả tới sau không thấy dòng thì mới yêu cầu xoá.
      if (photo.assetId() != null) {
        events.publish(new MediaDeleteRequested(photo.assetId()));
      }
    }
  }
}
