package vt.voyager.user_service.application.dto;

import java.util.UUID;

/** Những gì chỉ mục tìm người cần về một User; {@code nameKey} là tên đã bỏ dấu. */
public record UserCopy(UUID id, String nameKey, String username, boolean locked) {}
