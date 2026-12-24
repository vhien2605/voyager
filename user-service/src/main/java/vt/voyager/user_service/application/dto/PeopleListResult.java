package vt.voyager.user_service.application.dto;

import java.util.List;

public record PeopleListResult(List<PublicProfileResult> items, long total) {}
