package vt.voyager.notification_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Thay toàn bộ trạng thái ở client; {@code known} false thì không hiện chấm nào. */
public record PresenceSnapshot(boolean known, List<UUID> online) {}
