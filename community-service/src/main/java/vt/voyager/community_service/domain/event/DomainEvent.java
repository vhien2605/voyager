package vt.voyager.community_service.domain.event;

public sealed interface DomainEvent
    permits MessageCreated,
        MessageChanged,
        ConversationChanged,
        ImageRequested,
        VideoRequested,
        MediaDeleteRequested,
        CommentCreated,
        CommentsDeleted,
        PostMentioned {}
