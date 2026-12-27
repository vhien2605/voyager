package vt.voyager.trip_service.adapter.inbound.restful;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/** TC-006 bước 3, 4 (đọc header): thiếu → 428, sai dạng → 400. */
class RevisionsTest {
  @Test
  void etagIsQuotedRevision() {
    assertThat(Revisions.etag(5)).isEqualTo("\"5\"");
  }

  @Test
  void parsesQuotedAndBare() {
    assertThat(Revisions.expected("\"5\"")).isEqualTo(5);
    assertThat(Revisions.expected(" 12 ")).isEqualTo(12);
  }

  @Test
  void missingIsPreconditionRequired() {
    assertThatThrownBy(() -> Revisions.expected(null)).isInstanceOf(MissingIfMatchException.class);
    assertThatThrownBy(() -> Revisions.expected("  ")).isInstanceOf(MissingIfMatchException.class);
  }

  @Test
  void malformedIsValidation() {
    for (String bad : new String[] {"\"abc\"", "W/\"5\"", "-1", "1234567890123456789"}) {
      assertThatThrownBy(() -> Revisions.expected(bad))
          .as(bad)
          .isInstanceOf(InvalidInputException.class)
          .satisfies(e -> assertThat(((InvalidInputException) e).errors().get(0).field()).isEqualTo("If-Match"));
    }
  }
}
