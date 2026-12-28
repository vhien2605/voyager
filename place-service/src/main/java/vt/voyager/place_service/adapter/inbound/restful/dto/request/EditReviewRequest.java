package vt.voyager.place_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

public record EditReviewRequest(
    @NotNull Long version,
    Map<String, Object> scores,
    String comment,
    List<String> tags,
    String visitedMonth,
    List<String> photoIds,
    Boolean aiAllowed,
    Integer aiNoticeVersion) {}
