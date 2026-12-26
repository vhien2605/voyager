package vt.voyager.recommend_service.application.dto;

import java.util.List;

/** {@code next} null: đã hết. */
public record ChangesPage(List<SourceMessage> items, ChangesCursor next) {}
