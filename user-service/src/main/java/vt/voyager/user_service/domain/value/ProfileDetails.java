package vt.voyager.user_service.domain.value;

import java.time.LocalDate;
import java.util.Currency;
import java.util.Set;
import java.util.regex.Pattern;
import vt.voyager.user_service.domain.exception.InvalidFieldException;

/** Phần hồ sơ người dùng tự sửa. Chuỗi trống nghĩa là bỏ giá trị. */
public record ProfileDetails(
    String displayName,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    String language,
    String currency) {

  private static final Set<String> LANGUAGES = Set.of("vi", "en");
  private static final Pattern E164 = Pattern.compile("\\+[1-9]\\d{1,14}");

  public ProfileDetails {
    displayName = blankToNull(displayName);
    require(displayName == null || !PlainText.hasControl(displayName), "displayName");
    displayName =
        displayName == null ? null : blankToNull(PlainText.withoutHidden(displayName));
    bio = blankToNull(bio);
    location = blankToNull(location);
    phone = blankToNull(phone);
    require(
        displayName != null && PlainText.isVisible(displayName) && displayName.length() <= 100,
        "displayName");
    require(bio == null || bio.length() <= 500 && !PlainText.hasNul(bio), "bio");
    require(
        location == null || location.length() <= 200 && !PlainText.hasNul(location), "location");
    require(phone == null || E164.matcher(phone).matches(), "phone");
    require(language != null && LANGUAGES.contains(language), "language");
    require(isCurrency(currency), "currency");
  }

  /** Cần ngày hiện tại nên kiểm riêng với các field khác. */
  public void requireBornBefore(LocalDate today) {
    require(birthDate == null || birthDate.isBefore(today), "birthDate");
  }

  private static boolean isCurrency(String code) {
    try {
      return code != null && Currency.getInstance(code) != null;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static void require(boolean valid, String field) {
    if (!valid) {
      throw new InvalidFieldException(field);
    }
  }
}
