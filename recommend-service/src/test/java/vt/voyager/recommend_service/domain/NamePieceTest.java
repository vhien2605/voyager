package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;
import vt.voyager.recommend_service.domain.value.NamePiece;

class NamePieceTest {

  /** Chữ đã bỏ dấu ở user-service: giữ nguyên, kể cả khoảng trắng và ký tự đại diện. */
  @Test
  void theTextIsKeptAsItIs() {
    assertThat(NamePiece.of(" a%_*\\ ").value()).isEqualTo(" a%_*\\ ");
    assertThat(NamePiece.of("🌸🌸").value()).isEqualTo("🌸🌸");
    assertThat(NamePiece.of("a".repeat(100))).isEqualTo(NamePiece.of("a".repeat(100)));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"a", "🌸", "a\0", "a\uD800"})
  void tooShortOrUnreadableTextIsRefused(String text) {
    assertThatThrownBy(() -> NamePiece.of(text)).isInstanceOf(InvalidFieldException.class);
  }

  @Test
  void moreThanAHundredCodePointsIsRefused() {
    assertThatThrownBy(() -> NamePiece.of("a".repeat(101)))
        .isInstanceOf(InvalidFieldException.class);
  }
}
