package vt.voyager.place_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.ReviewPhotoFacade;

/** Xoá ảnh xin link rồi bỏ, và cho ảnh chờ xử lý quá lâu thành hỏng. */
@Component
@RequiredArgsConstructor
public class ReviewPhotoCleanupScheduler {
  private final ReviewPhotoFacade photos;

  @Scheduled(
      initialDelayString = "${voyager.review-uploads.cleanup-interval}",
      fixedDelayString = "${voyager.review-uploads.cleanup-interval}",
      scheduler = "reviewTaskScheduler")
  void cleanUp() {
    photos.cleanUp();
  }
}
