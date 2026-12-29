package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.aggregate.Review;

/** Các đánh giá của một trang; {@code next} là null khi hết. */
public record ReviewSlice(List<Review> reviews, ReviewCursor next) {}
