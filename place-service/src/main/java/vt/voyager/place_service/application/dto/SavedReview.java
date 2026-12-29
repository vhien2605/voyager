package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.aggregate.Review;

/** {@code created} là false khi người viết gửi lại một đánh giá đã lưu. */
public record SavedReview(Review review, boolean created) {}
