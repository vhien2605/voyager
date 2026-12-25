package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.adapter.configuration.MediaLinkProperties;
import vt.voyager.community_service.adapter.inbound.facade.MediaLinks;

/** TC-025 phần giờ: link sống hơn 5 và tối đa 10 phút, giống nhau trong một mốc 5 phút. */
class MediaLinksTest {
  private final MutableClock clock = new MutableClock();
  private final MediaLinks links =
      new MediaLinks(
          new MediaLinkProperties("http://cdn", HttpTestSupport.LINK_SECRET), clock);

  private static long expires(String link) {
    return Long.parseLong(URI.create(link).getQuery().split("[=&]")[1]);
  }

  private String at(long second, UUID asset) {
    clock.pin(Instant.ofEpochSecond(second));
    return links.link(asset, "480.jpg");
  }

  @Test
  void aHundredLinksAtDifferentMomentsAllLiveBetweenFiveAndTenMinutes() {
    var random = new Random(7);
    var asset = UUID.randomUUID();
    for (int i = 0; i < 100; i++) {
      long now = 1_700_000_000L + random.nextInt(10_000_000);

      var link = at(now, asset);

      assertThat(expires(link) - now).isGreaterThan(300).isLessThanOrEqualTo(600);
      assertThat(expires(link) % 300).isZero();
      long step = now / 300 * 300;
      assertThat(at(step, asset)).isEqualTo(link);
      assertThat(at(step + 299, asset)).isEqualTo(link);
      assertThat(at(step + 300, asset)).isNotEqualTo(link);
    }
  }

  @Test
  void theSignedTextIsExactlyThePathAndTheExpiry() {
    var asset = UUID.fromString("11111111-1111-1111-1111-111111111111");

    var link = URI.create(at(1_700_000_100L, asset));

    assertThat(link.getPath()).isEqualTo("/voyager-chat/" + asset + "/480.jpg");
    // Test tự tính HMAC, không gọi lại hàm của lớp được thử.
    assertThat(link.getQuery())
        .isEqualTo(
            "e=1700000700&s="
                + Hmac.hex(HttpTestSupport.LINK_SECRET, link.getPath() + "\n" + 1700000700L));
  }

  @Test
  void theSecretIsRequiredAndNeverShown() {
    for (var secret : new String[] {null, "", "ngắn", "${MEDIA_LINK_SECRET}"}) {
      assertThatThrownBy(() -> new MediaLinkProperties("http://cdn", secret))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageNotContaining("ngắn");
    }
    assertThat(new MediaLinkProperties("http://cdn", HttpTestSupport.LINK_SECRET).toString())
        .doesNotContain(HttpTestSupport.LINK_SECRET);
  }
}
