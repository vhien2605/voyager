package vt.voyager.community_service.application.dto;

/** Số người trong 7 ngày và điểm thịnh hành của một hashtag. */
public record HashtagActivity(String tag, long people, double score) {}
