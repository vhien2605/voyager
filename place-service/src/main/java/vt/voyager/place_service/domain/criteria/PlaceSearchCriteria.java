package vt.voyager.place_service.domain.criteria;

import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;

/**
 * Tiêu chí tìm Place đã kiểm tra. {@code query} đã cắt khoảng trắng, hoặc {@code null} khi không
 * có từ khoá hay từ khoá dưới 2 ký tự (US-001 tiêu chí 3).
 */
public record PlaceSearchCriteria(String query, int page, int size) {
  public static final int MAX_QUERY_LENGTH = 100;
  public static final int MIN_QUERY_LENGTH = 2;
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;

  public PlaceSearchCriteria {
    if (page < 0 || size < 1 || size > MAX_SIZE) {
      throw new InvalidPlaceInputException("INVALID_PAGE", "page hoặc size không hợp lệ");
    }
  }

  /** Đọc tham số thô từ request; ném {@link InvalidPlaceInputException} kèm mã lỗi khi sai. */
  public static PlaceSearchCriteria parse(String rawQuery, String rawPage, String rawSize) {
    return new PlaceSearchCriteria(
        normalizeQuery(rawQuery), number(rawPage, 0), number(rawSize, DEFAULT_SIZE));
  }

  public long offset() {
    return (long) page * size;
  }

  private static String normalizeQuery(String raw) {
    if (raw == null) {
      return null;
    }
    String trimmed = raw.strip();
    if (trimmed.length() > MAX_QUERY_LENGTH) {
      throw new InvalidPlaceInputException("INVALID_QUERY", "Từ khoá dài quá 100 ký tự");
    }
    return trimmed.length() < MIN_QUERY_LENGTH ? null : trimmed;
  }

  private static int number(String raw, int fallback) {
    if (raw == null) {
      return fallback;
    }
    try {
      return Integer.parseInt(raw);
    } catch (NumberFormatException e) {
      throw new InvalidPlaceInputException("INVALID_PAGE", "page hoặc size không phải số");
    }
  }
}
