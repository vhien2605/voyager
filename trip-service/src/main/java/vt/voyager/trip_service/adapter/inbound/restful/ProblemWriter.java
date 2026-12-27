package vt.voyager.trip_service.adapter.inbound.restful;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Lỗi của tầng bảo mật, cùng dạng {@code {"status":…,"code":"…"}} với ApiExceptionHandler. */
public final class ProblemWriter {
  private ProblemWriter() {}

  public static void write(HttpServletResponse response, int status, String code)
      throws IOException {
    response.setStatus(status);
    response.setContentType("application/problem+json");
    response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code + "\"}");
  }
}
