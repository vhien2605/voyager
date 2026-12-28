package vt.voyager.user_service.domain.event;

public sealed interface DomainEvent
    permits MediaUploadRequested,
        MediaDeleteRequested,
        FriendRequested,
        FriendRequestClosed,
        FriendAccepted,
        FriendRemoved,
        UserFollowed,
        UserBlocked,
        UserSearchChanged,
        UserLockChanged {}
