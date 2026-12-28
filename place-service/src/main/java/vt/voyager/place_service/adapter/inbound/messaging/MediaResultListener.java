package vt.voyager.place_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.adapter.configuration.ReviewPhotoConfig;
import vt.voyager.place_service.adapter.inbound.facade.ReviewPhotoFacade;
import vt.voyager.place_service.domain.value.PhotoError;

/**
 * Kết quả xử lý ảnh của media-worker; lặp hay sai thứ tự ra cùng kết quả. Manual ack sau khi commit;
 * lỗi thì sang hàng chờ, không chặn kết quả sau.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaResultListener {
  private final ReviewPhotoFacade photos;
  private final EventRetry retry;
  private final JsonMapper json;

  @RabbitListener(queues = ReviewPhotoConfig.RESULTS_QUEUE, ackMode = "MANUAL")
  public void onResult(Message message, Channel channel) throws IOException {
    Runnable work;
    try {
      work = parse(json.readTree(message.getBody()));
    } catch (RuntimeException e) {
      // Không ghi nội dung message vào log.
      log.error("Kết quả ảnh sai định dạng, chuyển DLQ: {}", e.getClass().getSimpleName());
      channel.basicNack(EventRetry.tag(message), false, false);
      return;
    }
    try {
      work.run();
    } catch (RuntimeException e) {
      log.warn("Chưa xử lý được kết quả ảnh: {}", e.getClass().getSimpleName());
      retry.retryOrGiveUp(message, channel, ReviewPhotoConfig.RESULTS_RETRY_QUEUE);
      return;
    }
    channel.basicAck(EventRetry.tag(message), false);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    String type = envelope.required("type").asString();
    JsonNode payload = envelope.required("payload");
    UUID photo = id(payload, "attachmentId");
    return switch (type) {
      case "media.attachment.ready" -> {
        UUID asset = id(payload, "assetId");
        int width = payload.required("width").intValue();
        int height = payload.required("height").intValue();
        yield () -> photos.ready(photo, asset, width, height);
      }
      case "media.attachment.failed" -> {
        PhotoError error = error(payload.required("code").asString());
        yield () -> photos.failed(photo, error);
      }
      default -> throw new IllegalArgumentException("Loại event lạ");
    };
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }

  /** media-worker thêm mã mới thì người viết vẫn thấy ảnh hỏng thay vì chờ mãi. */
  private static PhotoError error(String code) {
    try {
      return PhotoError.valueOf(code);
    } catch (IllegalArgumentException e) {
      return PhotoError.PROCESSING_FAILED;
    }
  }
}
