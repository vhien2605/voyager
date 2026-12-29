package vt.voyager.place_service.application.dto;

import java.util.List;

public record ReviewPage(List<ReviewView> items, ReviewCursor next) {}
