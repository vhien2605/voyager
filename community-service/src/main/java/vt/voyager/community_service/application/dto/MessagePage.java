package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.Person;

public record MessagePage(
    List<Message> items, List<Person> people, long lastSeq, int unreadCount) {}
