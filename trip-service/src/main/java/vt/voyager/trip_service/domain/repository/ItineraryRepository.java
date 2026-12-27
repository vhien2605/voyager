package vt.voyager.trip_service.domain.repository;

import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Itinerary;

/** Lịch trình hiện hành của một Trip, đọc và lưu như một khối (ADR-027). */
public interface ItineraryRepository {
  Itinerary load(UUID tripId);

  /** Thay toàn bộ Activity của Trip bằng nội dung của {@code itinerary}. */
  void save(Itinerary itinerary);
}
