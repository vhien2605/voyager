package vt.voyager.user_service.application.dto;

import java.util.List;

/** Những gì bảng tin cần biết về một người. */
public record FeedProfile(List<String> interests, List<String> styles, boolean personalized) {}
