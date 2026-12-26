package vt.voyager.place_service.application.dto;

import java.util.List;

public record PlacePageResult(List<PlaceSummaryResult> items, int page, int size, long total) {}
