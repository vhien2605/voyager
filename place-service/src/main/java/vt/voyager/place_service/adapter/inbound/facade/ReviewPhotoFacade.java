package vt.voyager.place_service.adapter.inbound.facade;

import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.PhotoUploadRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PhotoUploadResponse;
import vt.voyager.place_service.application.port.inbound.ReviewPhotoPort;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PhotoFile;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class ReviewPhotoFacade {
  private final ReviewPhotoPort photos;
  private final TransactionTemplate tx;

  public PhotoUploadResponse requestUploads(UUID user, PhotoUploadRequest request) {
    var files =
        request.files().stream()
            .map(
                f ->
                    f == null
                        ? new PhotoFile(null, null)
                        : new PhotoFile(f.contentType(), f.size()))
            .toList();
    // Ký link gọi kho nên ở ngoài giao dịch.
    var prepared = photos.prepare(new UserId(user), files);
    tx.executeWithoutResult(status -> photos.store(prepared));
    return new PhotoUploadResponse(
        IntStream.range(0, prepared.photos().size())
            .mapToObj(
                i ->
                    new PhotoUploadResponse.Item(
                        prepared.photos().get(i).id().value().toString(),
                        prepared.uploadUrls().get(i).toString(),
                        prepared.expiresAt()))
            .toList());
  }

  public void ready(UUID photoId, UUID assetId, Integer width, Integer height) {
    tx.executeWithoutResult(
        status -> photos.ready(new PhotoId(photoId), assetId, width, height));
  }

  public void failed(UUID photoId, PhotoError error) {
    tx.executeWithoutResult(status -> photos.failed(new PhotoId(photoId), error));
  }

  /** Mỗi lô một giao dịch, tới khi hết việc. */
  public void cleanUp() {
    while (Boolean.TRUE.equals(tx.execute(status -> photos.cleanUp()))) {
      // Còn lô đầy thì làm tiếp.
    }
  }
}
