package vt.voyager.place_service.domain.aggregate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePhoto;
import vt.voyager.place_service.domain.value.TicketPrice;

/** Một địa điểm trong danh mục của Voyager. Không mang giá phòng hay offer (RULE-03, RULE-09). */
public record Place(
    PlaceId id,
    String name,
    String description,
    Area area,
    List<PlaceCategory> categories,
    String address,
    Coordinates coordinates,
    TicketPrice ticketPrice,
    Integer suggestedDurationMinutes,
    OpeningHours openingHours,
    LocalDate dataUpdatedOn,
    List<PlacePhoto> photos) {

  public Place {
    Objects.requireNonNull(id);
    // Chỉ ảnh STORED, theo thứ tự hiển thị.
    photos = photos.stream().sorted(java.util.Comparator.comparingInt(PlacePhoto::position)).toList();
    categories = categories.stream().sorted().toList();
    if (categories.isEmpty()) {
      throw new IllegalArgumentException("Place cần ít nhất một danh mục");
    }
  }
}
