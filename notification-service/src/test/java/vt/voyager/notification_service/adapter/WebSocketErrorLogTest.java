package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Lỗi bất ngờ lúc bắt tay /ws không được đưa vé vào log. */
@ExtendWith(OutputCaptureExtension.class)
class WebSocketErrorLogTest extends RealtimeTestSupport {

  @Test
  void aBrokenTicketEntryIsA500WithoutTheTicketInTheLog(CapturedOutput output) throws Exception {
    String ticket = "ve-bi-mat-khong-duoc-ghi";
    var hash =
        MessageDigest.getInstance("SHA-256").digest(ticket.getBytes(StandardCharsets.UTF_8));
    redis
        .opsForValue()
        .set("ws-ticket:" + Base64.getUrlEncoder().withoutPadding().encodeToString(hash), "hong");

    assertThat(handshake(ticket, WEB)).isEqualTo(500);
    Thread.sleep(300);

    assertThat(output).contains(" ERROR ", "\tat ").doesNotContain(ticket);
  }
}
