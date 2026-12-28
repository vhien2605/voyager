package vt.voyager.place_service.domain.criteria;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.DestinationCode;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.ProvinceCode;

/**
 * Tiêu chí tìm Place đã kiểm tra. {@code query} đã cắt khoảng trắng, hoặc {@code null} khi không
 * có từ khoá hay từ khoá dưới 2 ký tự (US-001 tiêu chí 3). {@code categories} rỗng nghĩa là mọi
 * danh mục; {@code province}/{@code destination} {@code null} nghĩa là mọi vùng. Mã đúng định dạng
 * nhưng không tồn tại được use case kiểm (RULE-12).
 */
public record PlaceSearchCriteria(
    String query,
    Set<PlaceCategory> categories,
    ProvinceCode province,
    DestinationCode destination,
    boolean openNow,
    boolean fromFourStars,
    boolean byRating,
    int page,
    int size) {
  public static final int MAX_QUERY_LENGTH = 100;
  public static final int MIN_QUERY_LENGTH = 2;
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;

  public PlaceSearchCriteria {
    categories = Set.copyOf(categories);
    if (page < 0 || size < 1 || size > MAX_SIZE) {
      throw new InvalidPlaceInputException("INVALID_PAGE", "page hoặc size không hợp lệ");
    }
  }

  /**
   * Đọc tham số thô từ request. Tham số lặp lại được truyền đủ mọi giá trị; {@code null} nghĩa là
   * vắng. Ném {@link InvalidPlaceInputException} kèm mã lỗi khi sai (RULE-10…RULE-15, EC-008).
   */
  public static PlaceSearchCriteria parse(
      String rawQuery,
      List<String> rawCategories,
      List<String> rawProvinces,
      List<String> rawDestinations,
      List<String> rawAreas,
      List<String> rawOpenNow,
      String rawPage,
      String rawSize) {
    var categories = EnumSet.noneOf(PlaceCategory.class);
    if (rawCategories != null) {
      rawCategories.forEach(code -> categories.add(PlaceCategory.parse(code)));
    }
    String province = single(rawProvinces);
    String destination = single(rawDestinations);
    String area = single(rawAreas);
    String openNow = single(rawOpenNow);
    ProvinceCode provinceCode = province == null ? null : ProvinceCode.parse(province);
    DestinationCode destinationCode = destination == null ? null : DestinationCode.parse(destination);
    if (area != null) {
      // area là alias chuyển tiếp, không đi cùng tham số mới (ADR-009, RULE-12).
      if (province != null || destination != null) {
        throw new InvalidPlaceInputException(
            "INVALID_FILTER", "area không dùng cùng province hoặc destination");
      }
      switch (Area.parse(area)) {
        case HOI_AN -> destinationCode = new DestinationCode("HOI_AN");
        case DA_NANG -> provinceCode = new ProvinceCode("DA_NANG");
      }
    }
    return new PlaceSearchCriteria(
        normalizeQuery(rawQuery),
        categories,
        provinceCode,
        destinationCode,
        openNow != null && bool(openNow),
        false,
        false,
        number(rawPage, 0),
        number(rawSize, DEFAULT_SIZE));
  }

  /**
   * Thêm lọc Từ 4 sao và cách xếp (FR-010). {@code sort=NAME} là thứ tự vẫn dùng khi vắng tham
   * số.
   */
  public PlaceSearchCriteria withRating(List<String> rawMinRating, List<String> rawSort) {
    String minRating = single(rawMinRating);
    String sort = single(rawSort);
    if (minRating != null && !minRating.equals("4")) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "minRating chỉ nhận 4");
    }
    if (sort != null && !sort.equals("NAME") && !sort.equals("RATING")) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "sort phải là NAME hoặc RATING");
    }
    return new PlaceSearchCriteria(
        query,
        categories,
        province,
        destination,
        openNow,
        minRating != null,
        "RATING".equals(sort),
        page,
        size);
  }

  public long offset() {
    return (long) page * size;
  }

  private static String single(List<String> raw) {
    if (raw == null || raw.isEmpty()) {
      return null;
    }
    if (raw.size() > 1) {
      throw new InvalidPlaceInputException("INVALID_FILTER", "Tham số chỉ được có một giá trị");
    }
    return raw.getFirst();
  }

  private static boolean bool(String raw) {
    return switch (raw) {
      case "true" -> true;
      case "false" -> false;
      default -> throw new InvalidPlaceInputException("INVALID_FILTER", "openNow phải là true hoặc false");
    };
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
