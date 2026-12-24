package vt.voyager.user_service.domain.value;

import java.util.Collection;
import java.util.Currency;
import java.util.List;
import vt.voyager.user_service.domain.exception.InvalidFieldException;

/** Ngân sách là số nguyên minor unit kèm mã ISO 4217; hai giá trị đi cùng nhau. */
public record TravelPreference(
    List<TravelStyle> styles,
    List<Interest> interests,
    Long budgetMinor,
    String budgetCurrency) {

  public TravelPreference {
    styles = styles.stream().distinct().sorted().toList();
    interests = interests.stream().distinct().sorted().toList();
    require(budgetMinor == null || budgetMinor >= 0, "budgetMinor");
    require(budgetMinor != null || budgetCurrency == null, "budgetMinor");
    require(budgetMinor == null || isCurrency(budgetCurrency), "budgetCurrency");
  }

  public static TravelPreference empty() {
    return new TravelPreference(List.of(), List.of(), null, null);
  }

  /** Từ mã người dùng gửi; mã ngoài danh mục bị từ chối. */
  public static TravelPreference of(
      Collection<String> styles,
      Collection<String> interests,
      Long budgetMinor,
      String budgetCurrency) {
    return new TravelPreference(
        codes(TravelStyle.class, styles, "styles"),
        codes(Interest.class, interests, "interests"),
        budgetMinor,
        budgetCurrency);
  }

  private static <E extends Enum<E>> List<E> codes(
      Class<E> type, Collection<String> values, String field) {
    if (values == null) {
      return List.of();
    }
    try {
      return values.stream().map(value -> Enum.valueOf(type, value)).toList();
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new InvalidFieldException(field);
    }
  }

  private static boolean isCurrency(String code) {
    try {
      return code != null && Currency.getInstance(code) != null;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static void require(boolean valid, String field) {
    if (!valid) {
      throw new InvalidFieldException(field);
    }
  }
}
