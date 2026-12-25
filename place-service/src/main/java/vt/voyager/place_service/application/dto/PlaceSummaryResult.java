package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;

/** {@code thumbnailUrl} là URL ảnh nhỏ của ảnh STORED đầu tiên, hoặc {@code null}. */
public record PlaceSummaryResult(
    PlaceId id, String name, Area area, List<PlaceCategory> categories, String thumbnailUrl) {}
