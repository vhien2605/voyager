package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

public record EditPostRequest(
    Long version,
    String text,
    String visibility,
    List<UUID> attachmentIds,
    List<CreatePostRequest.Mention> mentions) {}
