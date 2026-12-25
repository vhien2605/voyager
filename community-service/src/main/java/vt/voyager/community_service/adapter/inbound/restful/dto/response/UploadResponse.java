package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UploadResponse(List<Slot> items) {

  public record Slot(UUID attachmentId, URI uploadUrl, Instant expiresAt) {}
}
