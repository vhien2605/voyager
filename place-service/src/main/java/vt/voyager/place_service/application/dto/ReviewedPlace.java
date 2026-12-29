package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.Region;

/** Địa điểm của một đánh giá ở tab hồ sơ. */
public record ReviewedPlace(
    PlaceId id,
    String name,
    Region region,
    List<PlaceCategory> categories,
    String thumbnailUrl) {}
