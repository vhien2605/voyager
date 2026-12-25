package vt.voyager.media_worker.adapter.configuration;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import vt.voyager.media_worker.application.port.inbound.MediaPort;
import vt.voyager.media_worker.application.usecase.MediaUseCase;
import vt.voyager.media_worker.domain.port.EventPublisherPort;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.port.VideoProcessorPort;
import vt.voyager.media_worker.domain.repository.InboxRepository;
import vt.voyager.media_worker.domain.repository.MediaAssetRepository;
import vt.voyager.media_worker.domain.repository.ProcessingJobRepository;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({StorageProperties.class, VideoProperties.class})
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  MediaPort mediaPort(
      ImageProcessorPort images,
      ObjectStoragePort storage,
      EventPublisherPort events,
      MediaAssetRepository assets,
      ProcessingJobRepository jobs,
      InboxRepository inbox,
      Clock clock,
      VideoProcessorPort videos,
      VideoProperties video) {
    return new MediaUseCase(
        images, storage, events, assets, jobs, inbox, clock, videos, video.timeLimit());
  }
}
