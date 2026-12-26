package vt.voyager.notification_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.notification_service.application.port.inbound.RealtimePort;
import vt.voyager.notification_service.domain.value.UserId;

/** Tín hiệu chat chỉ đi qua: không lưu, không đụng chuông (ADR-002). */
@Component
@RequiredArgsConstructor
public class ChatSignalFacade {
  private final RealtimePort realtime;

  public record PostSignal(UUID postId, UUID commentId) {}

  public record MessageSignal(UUID conversationId, long seq) {}

  public record ConversationSignal(UUID conversationId) {}

  public record Receipt(UUID userId, long deliveredSeq, long readSeq) {}

  public record ReceiptsSignal(UUID conversationId, List<Receipt> receipts) {}

  /** Người không có kết nối nào thì sổ kết nối bỏ qua ngay, không tốn gì. */
  public void signal(List<UUID> recipients, String type, Object data) {
    recipients.forEach(it -> realtime.send(new UserId(it), type, data));
  }
}
