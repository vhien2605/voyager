package vt.voyager.place_service.domain.value;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Ánh xạ giá trị {@code License} của Commons sang 7 mã của CHECK {@code place_photos} (RULE-11).
 * Mọi giá trị khác (NC, ND, PD, 2.5, GFDL…) không được dùng.
 */
public record CommonsLicense(String code, String url) {
  private static final Map<String, CommonsLicense> ALLOWED =
      Map.of(
          "cc0", new CommonsLicense("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
          "cc-by-2.0", new CommonsLicense("CC-BY-2.0", "https://creativecommons.org/licenses/by/2.0/"),
          "cc-by-3.0", new CommonsLicense("CC-BY-3.0", "https://creativecommons.org/licenses/by/3.0/"),
          "cc-by-4.0", new CommonsLicense("CC-BY-4.0", "https://creativecommons.org/licenses/by/4.0/"),
          "cc-by-sa-2.0", new CommonsLicense("CC-BY-SA-2.0", "https://creativecommons.org/licenses/by-sa/2.0/"),
          "cc-by-sa-3.0", new CommonsLicense("CC-BY-SA-3.0", "https://creativecommons.org/licenses/by-sa/3.0/"),
          "cc-by-sa-4.0", new CommonsLicense("CC-BY-SA-4.0", "https://creativecommons.org/licenses/by-sa/4.0/"));

  public static Optional<CommonsLicense> of(String commonsValue) {
    if (commonsValue == null) {
      return Optional.empty();
    }
    return Optional.ofNullable(ALLOWED.get(commonsValue.strip().toLowerCase(Locale.ROOT)));
  }
}
