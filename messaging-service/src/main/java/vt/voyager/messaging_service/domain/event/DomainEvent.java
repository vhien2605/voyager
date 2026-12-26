package vt.voyager.messaging_service.domain.event;

public sealed interface DomainEvent
    permits MessageCreated,
        MessageChanged,
        ConversationChanged,
        ConversationRemoved,
        ImageRequested,
        VideoRequested,
        MediaDeleteRequested {}
