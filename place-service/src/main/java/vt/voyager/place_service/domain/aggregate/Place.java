package vt.voyager.place_service.domain.aggregate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePhoto;
import vt.voyager.place_service.domain.value.ProviderReference;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.TicketPrice;

/** Một địa điểm trong danh mục của Voyager. Không mang giá phòng hay offer (RULE-03, RULE-09). */
public record Place(
    PlaceId id,
    String name,
    String description,
    Region region,
    List<PlaceCategory> categories,
    String address,
    Coordinates coordinates,
    TicketPrice ticketPrice,
    Integer suggestedDurationMinutes,
    OpeningHours openingHours,
    LocalDate dataUpdatedOn,
    List<PlacePhoto> photos,
    List<ProviderReference> references,
    String website,
    List<DataSource> dataSources) {

  public Place {
    Objects.requireNonNull(id);
    references = List.copyOf(references);
    // Nguồn khác SEED của Place, theo chữ cái (ADR-013).
    dataSources = dataSources.stream().distinct().sorted(java.util.Comparator.comparing(Enum::name)).toList();
    // Chỉ ảnh STORED, theo thứ tự hiển thị.
    photos = photos.stream().sorted(java.util.Comparator.comparingInt(PlacePhoto::position)).toList();
    categories = categories.stream().sorted().toList();
    if (categories.isEmpty()) {
      throw new IllegalArgumentException("Place cần ít nhất một danh mục");
    }
  }

  /** Mã của Place bên {@code provider}, hoặc {@code null}. */
  public String externalId(String provider) {
    return references.stream()
        .filter(r -> r.provider().equals(provider))
        .map(ProviderReference::externalId)
        .findFirst()
        .orElse(null);
  }

  /** FR-011: có HOTEL, RESTAURANT hoặc CAFE, có mã GOOGLE và chưa có ảnh CC đã lưu. */
  public boolean providerPhotosEligible() {
    return categories.stream().anyMatch(PROVIDER_PHOTO_CATEGORIES::contains)
        && externalId(ProviderReference.GOOGLE) != null
        && photos.isEmpty();
  }

  private static final java.util.Set<PlaceCategory> PROVIDER_PHOTO_CATEGORIES =
      java.util.EnumSet.of(PlaceCategory.HOTEL, PlaceCategory.RESTAURANT, PlaceCategory.CAFE);
}
