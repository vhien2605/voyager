package vt.voyager.messaging_service.application.dto;


public record SentMessage(MessageView message, boolean created) {}
