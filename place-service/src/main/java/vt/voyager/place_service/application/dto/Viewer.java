package vt.voyager.place_service.application.dto;

import vt.voyager.place_service.domain.value.UserId;

/** Người đã đăng nhập đang đọc; khách thì không có Viewer. */
public record Viewer(UserId id, boolean moderator) {}
