package vt.voyager.messaging_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;

public record MarkReadRequest(@NotNull Long seq) {}
