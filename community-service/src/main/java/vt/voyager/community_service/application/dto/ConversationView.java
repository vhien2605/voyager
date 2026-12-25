package vt.voyager.community_service.application.dto;

import java.util.Map;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;

/** {@code people} có đủ mọi thành viên; {@code muted} là của người đang hỏi. */
public record ConversationView(
    Conversation conversation,
    Map<UserId, Person> people,
    boolean canSend,
    boolean blockedByMe,
    boolean muted) {}
