package vt.voyager.messaging_service.domain.value;

/** Câu trả lời của user-service về một người, nhìn từ người hỏi. */
public record Messageable(boolean allowed, boolean blockedByMe) {}
