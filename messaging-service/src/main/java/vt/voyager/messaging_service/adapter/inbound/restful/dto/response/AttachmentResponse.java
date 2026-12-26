package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.util.UUID;

/** Mọi trường luôn có mặt; {@code small} và {@code large} là Signed link, chỉ khi {@code READY}. */
public record AttachmentResponse(
    UUID id,
    String kind,
    String status,
    Integer width,
    Integer height,
    Integer durationMs,
    String error,
    String small,
    String large) {}
