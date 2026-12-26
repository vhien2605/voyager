package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.aggregate.Comment;

public record SentComment(Comment comment, boolean created) {}
