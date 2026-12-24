package vt.voyager.notification_service.adapter.inbound.restful;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.MediaType;

/** Problem Details cho lỗi phát sinh trong filter, trước khi tới controller. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProblemWriter {
  public static void write(HttpServletResponse response, int status, String code)
      throws IOException {
    response.setStatus(status);
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code + "\"}");
  }
}
