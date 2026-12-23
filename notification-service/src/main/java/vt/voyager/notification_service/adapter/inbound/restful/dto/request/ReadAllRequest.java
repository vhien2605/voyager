package vt.voyager.notification_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;

public record ReadAllRequest(@NotNull Long upTo) {}
