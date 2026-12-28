package vt.voyager.place_service.application.dto;

import java.util.Map;
import vt.voyager.place_service.domain.value.PlaceId;

public record AuthorReviews(ReviewPage page, Map<PlaceId, ReviewedPlace> places) {}
