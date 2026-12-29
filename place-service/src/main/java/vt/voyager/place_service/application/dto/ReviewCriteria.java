package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewLevel;
import vt.voyager.place_service.domain.value.ReviewTag;

/** Một trang đánh giá của một địa điểm; {@code level}, {@code tag}, {@code cursor} bỏ trống được. */
public record ReviewCriteria(
    PlaceId placeId,
    ReviewSort sort,
    ReviewLevel level,
    boolean photosOnly,
    ReviewTag tag,
    ReviewCursor cursor,
    int size) {}
