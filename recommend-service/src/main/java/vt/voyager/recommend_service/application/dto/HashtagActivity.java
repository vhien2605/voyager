package vt.voyager.recommend_service.application.dto;

import java.util.List;
import vt.voyager.recommend_service.domain.aggregate.HashtagCopy;

/** Một trang số người của các hashtag; {@code next} null: đã hết. */
public record HashtagActivity(List<HashtagCopy> items, String next) {}
