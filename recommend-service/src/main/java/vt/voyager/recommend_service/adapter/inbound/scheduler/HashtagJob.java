package vt.voyager.recommend_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.facade.HashtagFacade;

/** Mỗi nhịp chỉ làm khi tới hạn, nên lượt hỏng được thử lại sớm. */
@Slf4j
@Component
@RequiredArgsConstructor
public class HashtagJob {
  private final HashtagFacade hashtags;

  @Scheduled(fixedDelayString = "${voyager.hashtags.tick}")
  void run() {
    try {
      hashtags.sync();
    } catch (RuntimeException e) {
      log.warn("Đọc số người của hashtag chưa xong: {}", e.getClass().getSimpleName());
    }
  }
}
