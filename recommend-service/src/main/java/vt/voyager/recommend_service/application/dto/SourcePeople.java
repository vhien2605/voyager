package vt.voyager.recommend_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;

/** Một trang người ở nguồn; {@code next} là null khi hết. */
public record SourcePeople(List<PersonCopy> items, UUID next) {}
