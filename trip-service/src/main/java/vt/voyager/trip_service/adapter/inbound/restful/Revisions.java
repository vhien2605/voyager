package vt.voyager.trip_service.adapter.inbound.restful;

import java.util.regex.Pattern;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/** ETag và If-Match dạng {@code "<revision>"} (ADR-028). */
public final class Revisions {
  private static final Pattern VALUE = Pattern.compile("\"?(\\d{1,18})\"?");

  private Revisions() {}

  public static String etag(long revision) {
    return "\"" + revision + "\"";
  }

  /** Thiếu thì 428, sai dạng thì 400. */
  public static long expected(String ifMatch) {
    if (ifMatch == null || ifMatch.isBlank()) {
      throw new MissingIfMatchException();
    }
    var m = VALUE.matcher(ifMatch.strip());
    if (!m.matches()) {
      throw new InvalidInputException("If-Match", "INVALID");
    }
    return Long.parseLong(m.group(1));
  }
}
