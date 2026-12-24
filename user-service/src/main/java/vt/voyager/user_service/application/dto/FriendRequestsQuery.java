package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record FriendRequestsQuery(UUID userId, String direction, int page, int size) {}
