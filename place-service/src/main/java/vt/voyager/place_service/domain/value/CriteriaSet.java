package vt.voyager.place_service.domain.value;

import static vt.voyager.place_service.domain.value.Criterion.*;

import java.util.Collection;
import java.util.List;

/** Năm bộ tiêu chí, theo đúng thứ tự ưu tiên D4; thứ tự trong mỗi bộ là thứ tự hiện ra. */
public enum CriteriaSet {
  HOTEL(LOCATION, ROOM, SERVICE, VALUE),
  DINING(LOCATION, FOOD, STAFF, SPACE, VALUE),
  MARKET(LOCATION, GOODS, CLEANLINESS, VALUE, ATMOSPHERE),
  OUTDOOR(LOCATION, SCENERY, CLEANLINESS, SAFETY, UNCROWDED),
  SIGHT(LOCATION, SCENERY, SERVICE, VALUE, UNCROWDED);

  private final List<Criterion> criteria;

  CriteriaSet(Criterion... criteria) {
    this.criteria = List.of(criteria);
  }

  public List<Criterion> criteria() {
    return criteria;
  }

  /** Địa điểm thuộc nhiều loại thì lấy bộ đứng trước. */
  public static CriteriaSet of(Collection<PlaceCategory> categories) {
    if (categories.contains(PlaceCategory.HOTEL)) {
      return HOTEL;
    }
    if (categories.contains(PlaceCategory.RESTAURANT) || categories.contains(PlaceCategory.CAFE)) {
      return DINING;
    }
    if (categories.contains(PlaceCategory.MARKET)) {
      return MARKET;
    }
    if (categories.contains(PlaceCategory.BEACH) || categories.contains(PlaceCategory.NATURE)) {
      return OUTDOOR;
    }
    return SIGHT;
  }
}
