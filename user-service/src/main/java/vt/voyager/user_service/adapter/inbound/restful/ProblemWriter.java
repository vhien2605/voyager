package vt.voyager.user_service.adapter.inbound.restful;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;

/** Problem Details cho lỗi phát sinh trong filter, trước khi tới controller. */
public final class ProblemWriter {
  private ProblemWriter() {}

  public static void write(HttpServletResponse response, int status, String code)
      throws IOException {
    response.setStatus(status);
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code + "\"}");
  }
}
