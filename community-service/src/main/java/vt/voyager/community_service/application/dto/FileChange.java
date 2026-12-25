package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;

/**
 * File mà một lần đăng hoặc sửa muốn có, theo thứ tự hiện. {@code video}: có video mới được gắn, nên
 * phải khoá người đăng trước khi khoá dòng bài.
 */
public record FileChange(List<UUID> ids, boolean video) {}
