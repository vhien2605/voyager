package vt.voyager.community_service.domain.event;

public sealed interface DomainEvent
    permits MessageCreated,
        MessageChanged,
        ConversationChanged,
        ImageRequested,
        VideoRequested,
        MediaDeleteRequested,
        ContentRemoved,
        CommentCreated,
        CommentsDeleted,
        PostFilesChanged,
        PostMentioned,
        PostReactionChanged {}
