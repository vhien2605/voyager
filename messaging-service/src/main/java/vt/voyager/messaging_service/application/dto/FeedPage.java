package vt.voyager.messaging_service.application.dto;

import java.util.List;

/** {@code next} null là đã tới tin mới nhất. */
public record FeedPage(List<FeedMessage> items, FeedCursor next) {}
