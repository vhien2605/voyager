package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RatingSummary;

/** {@code thumbnailUrl} là URL ảnh nhỏ của ảnh STORED đầu tiên, hoặc {@code null}. */
public record PlaceSummaryResult(
    PlaceId id,
    String name,
    Region region,
    List<PlaceCategory> categories,
    String thumbnailUrl,
    List<DataSource> dataSources,
    RatingSummary rating) {}
