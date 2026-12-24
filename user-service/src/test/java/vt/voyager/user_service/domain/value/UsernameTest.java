package vt.voyager.user_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.UsernameCooldownException;

class UsernameTest {
  private static final Instant CHANGED = Instant.parse("2026-01-01T00:00:00Z");

  @Test
  void keepsTheTypedCaseButComparesInLowerCase() {
    Username name = Username.of(" @Minh.Anh_1 ");

    assertThat(name.value()).isEqualTo("Minh.Anh_1");
    assertThat(name.key()).isEqualTo("minh.anh_1");
  }

  @Test
  void acceptsThreeToThirtyCharacters() {
    assertThat(Username.of("abc").key()).hasSize(3);
    assertThat(Username.of("a".repeat(30)).key()).hasSize(30);
    assertThatThrownBy(() -> Username.of("ab")).isInstanceOf(InvalidFieldException.class);
    assertThatThrownBy(() -> Username.of("a".repeat(31))).isInstanceOf(InvalidFieldException.class);
    assertThatThrownBy(() -> Username.of(null)).isInstanceOf(InvalidFieldException.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"admin", "Administrator", "VOYAGER", "support", "system", "moderator", "api"})
  void refusesReservedWords(String word) {
    assertThatThrownBy(() -> Username.of(word)).isInstanceOf(InvalidFieldException.class);
  }

  @Test
  void aGeneratedNameIsAValidName() {
    Username name = Username.generate(new Random(1));

    assertThat(name.value()).matches("user_[a-z0-9]{10}");
    assertThat(Username.of(name.value())).isEqualTo(name);
  }

  @Test
  void theNextChangeOpensExactlyThirtyDaysLater() {
    var owned = new OwnedUsername(Username.of("minhanh"), CHANGED);
    Instant opens = CHANGED.plus(Duration.ofDays(30));

    assertThat(owned.changeableAt(opens.minusSeconds(1))).contains(opens);
    assertThatThrownBy(() -> owned.requireChangeable(opens.minusSeconds(1)))
        .isInstanceOfSatisfying(
            UsernameCooldownException.class, e -> assertThat(e.getAvailableAt()).isEqualTo(opens));
    assertThat(owned.changeableAt(opens)).isEmpty();
    assertThatCode(() -> owned.requireChangeable(opens)).doesNotThrowAnyException();
  }

  @Test
  void aGeneratedNameCanBeChangedAtOnce() {
    assertThat(new OwnedUsername(Username.of("minhanh"), null).changeableAt(CHANGED)).isEmpty();
  }
}
