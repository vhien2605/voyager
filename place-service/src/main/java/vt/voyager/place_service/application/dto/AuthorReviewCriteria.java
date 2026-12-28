package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.value.UserId;

/** Một trang đánh giá của một người viết; {@code sort} là NEWEST hoặc HIGHEST. */
public record AuthorReviewCriteria(
    UserId authorId, ReviewSort sort, ReviewCursor cursor, int size) {}
