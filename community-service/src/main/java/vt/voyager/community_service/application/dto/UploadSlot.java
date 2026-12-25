package vt.voyager.community_service.application.dto;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record UploadSlot(UUID attachmentId, URI uploadUrl, Instant expiresAt) {}
