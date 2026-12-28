package vt.voyager.place_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Nội dung được kiểm ở domain; {@code scores} để kiểu thô để số lẻ, chữ không bị tự đổi thành số. */
public record CreateReviewRequest(
    @NotNull UUID reviewId,
    @NotNull UUID placeId,
    Map<String, Object> scores,
    String comment,
    List<String> tags,
    String visitedMonth,
    List<String> photoIds,
    Boolean aiAllowed,
    Integer aiNoticeVersion) {}
