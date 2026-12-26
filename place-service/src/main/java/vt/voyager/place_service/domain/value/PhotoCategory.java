package vt.voyager.place_service.domain.value;

import java.util.UUID;

/** Category Commons gắn với một Place, chờ mở rộng thành Photo Candidate (ADR-024). */
public record PhotoCategory(UUID id, PlaceId placeId, CommonsCategoryName name, int attempts) {}
