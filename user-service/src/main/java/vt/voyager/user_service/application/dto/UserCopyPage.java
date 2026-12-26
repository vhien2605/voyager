package vt.voyager.user_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Một trang theo mã User; {@code next} là null khi hết. */
public record UserCopyPage(List<UserCopy> items, UUID next) {}
