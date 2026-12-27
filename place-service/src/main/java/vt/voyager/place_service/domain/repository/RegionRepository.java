package vt.voyager.place_service.domain.repository;

import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.value.IngestTarget;
import vt.voyager.place_service.domain.value.Destination;
import vt.voyager.place_service.domain.value.DestinationCode;
import vt.voyager.place_service.domain.value.Province;
import vt.voyager.place_service.domain.value.ProvinceCode;

/** Bảng tham chiếu Province và Destination (ADR-009). */
public interface RegionRepository {
  Optional<Province> findProvince(ProvinceCode code);

  Optional<Destination> findDestination(DestinationCode code);

  /** Mọi Province, theo mã hành chính. */
  List<Province> provinces();

  /** Province có ít nhất một Place, theo mã hành chính. */
  List<Province> provincesWithPlaces();

  /** Mọi Destination của các Province đã cho, theo Province rồi theo tên. */
  List<Destination> destinationsOf(List<ProvinceCode> provinces);

  /** Province có {@code osm_relation_id}, kèm relation của các Destination; không có thì rỗng. */
  Optional<IngestTarget> ingestTarget(String province);
}
