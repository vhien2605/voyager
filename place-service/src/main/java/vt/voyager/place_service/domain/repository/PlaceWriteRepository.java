package vt.voyager.place_service.domain.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.ExistingPlace;
import vt.voyager.place_service.domain.value.NearbyPlace;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * Ghi danh mục Place khi gộp candidate (ADR-012, ADR-013). Mỗi hàm là một câu lệnh; worker gọi
 * chúng trong một transaction cho mỗi candidate, nên Place luôn được ghi trọn.
 */
public interface PlaceWriteRepository {
  Optional<NearbyPlace> findByRef(String provider, String externalId);

  /** Place seed cùng Province có {@code name_key} bằng {@code nameKey}. */
  List<NearbyPlace> seedsByNameKey(String province, String nameKey);

  /**
   * Place cùng Province trong khung bao {@code distanceM} quanh {@code at}; {@code similarity} so
   * với {@code nameKey}.
   */
  List<NearbyPlace> nearby(String province, Coordinates at, double distanceM, String nameKey);

  Optional<ExistingPlace> existing(PlaceId id);

  /** Place mới {@code origin = 'INGEST'}; các trường khác được ghi bằng các hàm bên dưới. */
  void insertPlace(PlaceId id, String name, String province, String destination, LocalDate dataDate);

  void updateName(PlaceId id, String name);

  void updateAddress(PlaceId id, String address);

  void updateCoordinates(PlaceId id, Coordinates coordinates);

  void updateWebsite(PlaceId id, String website);

  void replaceCategories(PlaceId id, Set<PlaceCategory> categories);

  void replaceOpeningHours(PlaceId id, OpeningHours hours);

  void addReference(PlaceId id, String provider, String externalId);

  void setSources(PlaceId id, Set<PlaceField> fields, DataSource source);

  void touch(PlaceId id);
}
