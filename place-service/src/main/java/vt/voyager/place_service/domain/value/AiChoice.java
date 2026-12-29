package vt.voyager.place_service.domain.value;

import java.time.Instant;
import vt.voyager.place_service.domain.exception.InvalidReviewException;

/** Cho AI đọc hay không, lúc nào chọn, và câu báo bản nào đã hiện (D23). */
public record AiChoice(boolean allowed, int noticeVersion, Instant chosenAt) {

  public AiChoice {
    if (noticeVersion < 1) {
      throw new InvalidReviewException("aiNoticeVersion", "Thiếu phiên bản câu báo");
    }
  }

  public static AiChoice of(Boolean allowed, Integer noticeVersion, Instant now) {
    if (allowed == null) {
      throw new InvalidReviewException("aiAllowed", "Hãy chọn cho AI đọc hay không");
    }
    return new AiChoice(allowed, noticeVersion == null ? 0 : noticeVersion, now);
  }
}
