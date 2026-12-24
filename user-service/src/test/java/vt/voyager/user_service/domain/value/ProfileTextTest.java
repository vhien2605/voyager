package vt.voyager.user_service.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.exception.InvalidFieldException;

/** B-3: chữ người dùng gõ không được làm hỏng database hay giả tên người khác. */
class ProfileTextTest {
  private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
  // Cờ trắng + ZWJ + cầu vồng (có U+FE0F), người da màu + ZWJ + laptop, cờ xứ Anh (ký tự tag).
  private static final String FLAG = "\uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08";
  private static final String CODER = "\uD83D\uDC69\uD83C\uDFFD\u200D\uD83D\uDCBB";
  private static final String ENGLAND =
      "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F";

  @ParameterizedTest
  @ValueSource(
      strings = {
        "An\u0000", "A\u0007n", "An\nBình", "An\u007f", "An\u0085B", "\u200B\u200B", "\u202E",
        " \u2066 \u2069 ", "\u0301\u0301", "\u3164", "\u2800", "\u200D"
      })
  void refusesADisplayNameWithControlsOrNothingToSee(String name) {
    assertThatThrownBy(() -> named(name))
        .isInstanceOf(InvalidFieldException.class)
        .hasFieldOrPropertyWithValue("field", "displayName");
  }

  @Test
  void removesInvisibleAndDirectionCharacters() {
    assertThat(named("\u202EAn\u200B \u2066Bình\u2069\uFEFF\u00AD").displayName())
        .isEqualTo("An Bình");
    assertThat(named("Ad\u200Dmin").displayName()).isEqualTo("Admin");
  }

  @Test
  void keepsEmojiAndVietnameseMarks() {
    String decomposed = Normalizer.normalize("Nguyễn Ánh", Normalizer.Form.NFD);
    for (String name : new String[] {FAMILY, FLAG, CODER, ENGLAND, decomposed, "Đỗ \uD83C\uDF0A"}) {
      assertThat(named(name).displayName()).isEqualTo(name);
    }
  }

  @Test
  void refusesNulInTheOtherTexts() {
    assertThatThrownBy(() -> details("An", "a\u0000", null))
        .hasFieldOrPropertyWithValue("field", "bio");
    assertThatThrownBy(() -> details("An", null, "a\u0000"))
        .hasFieldOrPropertyWithValue("field", "location");
    assertThat(details("An", "dòng một\ndòng hai\t.", null).bio()).contains("\n");
  }

  @Test
  void aNameFromTheIdentityProviderIsCleanedNotRefused() {
    assertThat(fromToken("An\u0000\u202E\nBình")).isEqualTo("An Bình");
    assertThat(fromToken("\u200B\u0000")).isEqualTo("an");
    assertThat(fromToken(FAMILY)).isEqualTo(FAMILY);
    // Cắt ở 100 không được chẻ đôi một emoji.
    assertThat(fromToken("a".repeat(99) + "\uD83C\uDF0A")).isEqualTo("a".repeat(99));
  }

  private static String fromToken(String name) {
    return Profile.create(new UserId(UUID.randomUUID()), "an@example.test", name).displayName();
  }

  private static ProfileDetails named(String name) {
    return details(name, null, null);
  }

  private static ProfileDetails details(String name, String bio, String location) {
    return new ProfileDetails(name, bio, location, null, null, "vi", "VND");
  }
}
