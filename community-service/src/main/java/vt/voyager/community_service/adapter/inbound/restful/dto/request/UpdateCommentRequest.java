package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record UpdateCommentRequest(
    @NotNull Long version, String text, UUID attachmentId, List<CreatePostRequest.Mention> mentions) {}
