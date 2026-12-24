package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.Message;

public record SentMessage(Message message, boolean created) {}
