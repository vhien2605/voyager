package vt.voyager.recommend_service.application.dto;

import java.util.List;
import java.util.UUID;

/** {@code next} null: đã hết. */
public record SourcePosts(List<SourcePost> items, UUID next) {}
