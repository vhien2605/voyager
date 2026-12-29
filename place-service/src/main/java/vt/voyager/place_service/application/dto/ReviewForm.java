package vt.voyager.place_service.application.dto;

import java.util.List;
import java.util.Map;

/** Nội dung người viết gửi lên, chưa kiểm. */
public record ReviewForm(
    Map<String, Object> scores,
    String comment,
    List<String> tags,
    String visitedMonth,
    List<String> photoIds,
    Boolean aiAllowed,
    Integer aiNoticeVersion) {}
