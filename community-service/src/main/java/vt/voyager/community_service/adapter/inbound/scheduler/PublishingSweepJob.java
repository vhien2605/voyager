package vt.voyager.community_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;

/** Huỷ bài và bản sửa chờ chỉ mục quá hạn (FR-002, FR-006). */
@Component
@RequiredArgsConstructor
public class PublishingSweepJob {
  private final PublishingFacade publishing;

  @Scheduled(
      initialDelayString = "${voyager.publishing.sweep.initial-delay}",
      fixedDelayString = "${voyager.publishing.sweep.interval}")
  public void run() {
    publishing.sweep();
  }
}
