package vt.voyager.messaging_service.application.dto;

import java.util.List;
import vt.voyager.messaging_service.domain.value.Person;

public record MessagePage(
    List<MessageView> items, List<Person> people, long lastSeq, int unreadCount) {}
