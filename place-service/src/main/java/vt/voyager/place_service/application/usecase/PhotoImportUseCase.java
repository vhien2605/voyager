package vt.voyager.place_service.application.usecase;

import java.util.HashSet;
import java.util.UUID;
import vt.voyager.place_service.application.port.inbound.PhotoImportPort;
import vt.voyager.place_service.domain.exception.PhotoUnavailableException;
import vt.voyager.place_service.domain.port.PhotoSourceFetcher;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.repository.PlacePhotoRepository;
import vt.voyager.place_service.domain.value.PhotoImportOutcome;
import vt.voyager.place_service.domain.value.PhotoImportTask;

/**
 * Nhập ảnh CC (FR-009): tải hai cỡ từ nguồn, ghi vào bucket, rồi đặt STORED. Ảnh REMOVED thì xoá
 * object. Mỗi ảnh được xử lý nhiều nhất một lần trong một lượt.
 */
public class PhotoImportUseCase implements PhotoImportPort {
  static final String THUMB = "thumb";
  static final String DISPLAY = "display";

  private final PlacePhotoRepository photos;
  private final PhotoSourceFetcher fetcher;
  private final PhotoStorage storage;

  public PhotoImportUseCase(
      PlacePhotoRepository photos, PhotoSourceFetcher fetcher, PhotoStorage storage) {
    this.photos = photos;
    this.fetcher = fetcher;
    this.storage = storage;
  }

  @Override
  public int runOnce(int maxItems) {
    var done = new HashSet<UUID>();
    while (done.size() < maxItems) {
      UUID processed = photos.processNext(done, this::process);
      if (processed == null) {
        break;
      }
      done.add(processed);
    }
    return done.size();
  }

  private PhotoImportOutcome process(PhotoImportTask task) {
    if (task.removed()) {
      try {
        for (String key : new String[] {task.thumbKey(), task.displayKey()}) {
          if (key != null) {
            storage.delete(key);
          }
        }
        return new PhotoImportOutcome.Cleared();
      } catch (PhotoUnavailableException e) {
        return new PhotoImportOutcome.ClearFailed(e.getMessage());
      }
    }
    try {
      var thumb = fetcher.fetch(task.thumbSource());
      var display = fetcher.fetch(task.displaySource());
      String thumbKey = task.keyFor(THUMB);
      String displayKey = task.keyFor(DISPLAY);
      storage.put(thumbKey, thumb);
      storage.put(displayKey, display);
      return new PhotoImportOutcome.Stored(thumbKey, displayKey);
    } catch (PhotoUnavailableException e) {
      return new PhotoImportOutcome.Failed(e.getMessage());
    }
  }
}
