package vt.voyager.community_service.domain.event;

public sealed interface DomainEvent
    permits ImageRequested,
        VideoRequested,
        MediaDeleteRequested,
        ContentRemoved,
        CommentCreated,
        CommentsDeleted,
        PostFilesChanged,
        PostMentioned,
        PostReactionChanged,
        PostIndexRequested,
        PostIndexChanged {}
