package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Person;

/** Một đánh giá kèm người viết; {@code author} là null khi chưa hỏi được tên. */
public record ReviewView(Review review, Person author) {}
