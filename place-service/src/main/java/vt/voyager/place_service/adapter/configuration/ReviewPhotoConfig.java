package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import java.time.Clock;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import vt.voyager.place_service.application.port.inbound.ReviewPhotoPort;
import vt.voyager.place_service.application.usecase.ReviewPhotoUseCase;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.port.UploadStoragePort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;

/** Ảnh của đánh giá: use case, kho file tải lên và hàng đợi với media-worker. */
@Configuration
@EnableConfigurationProperties({ReviewUploadProperties.class, MediaLinkProperties.class})
public class ReviewPhotoConfig {
  public static final String RESULTS_QUEUE = "place.media-result.q";
  public static final String RESULTS_RETRY_QUEUE = RESULTS_QUEUE + ".retry";

  @Bean
  ReviewPhotoPort reviewPhotoPort(
      ReviewPhotoRepository photos,
      ContributorRepository contributors,
      UploadStoragePort storage,
      EventPublisherPort events,
      Clock clock) {
    return new ReviewPhotoUseCase(photos, contributors, storage, events, clock);
  }

  @Bean
  S3Presigner s3Presigner(StorageProperties storage) {
    return S3Presigner.builder()
        .endpointOverride(URI.create(storage.endpoint()))
        .region(Region.US_EAST_1)
        .credentialsProvider(StorageConfig.credentials(storage))
        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
        .build();
  }

  /**
   * Hàng nhận kết quả của media-worker và hàng việc của nó, khai giống hệt bên đó: yêu cầu gửi khi
   * worker chưa chạy không bị bỏ.
   */
  @Bean
  Declarables reviewPhotoMessaging() {
    var requests = new TopicExchange("voyager.place");
    var results = new TopicExchange("voyager.media");
    Queue work = durable("media.q");
    Queue reply = durable(RESULTS_QUEUE);
    // Không có consumer: message nằm đây tới khi hết hạn thì broker trả về hàng kết quả.
    Queue retry =
        QueueBuilder.durable(RESULTS_RETRY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(RESULTS_QUEUE)
            .build();
    return new Declarables(
        requests,
        results,
        work,
        QueueBuilder.durable("media.q.dlq").build(),
        reply,
        QueueBuilder.durable(RESULTS_QUEUE + ".dlq").build(),
        retry,
        BindingBuilder.bind(work).to(requests).with("media.attachment.image.requested"),
        BindingBuilder.bind(work).to(requests).with("media.delete.requested"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.ready.place"),
        BindingBuilder.bind(reply).to(results).with("media.attachment.failed.place"));
  }

  private static Queue durable(String name) {
    return QueueBuilder.durable(name)
        .deadLetterExchange("")
        .deadLetterRoutingKey(name + ".dlq")
        .build();
  }
}
