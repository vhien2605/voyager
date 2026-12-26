package vt.voyager.community_service.application.dto;

import java.util.List;

/** Một trang cho recommend-service; {@code next} trống khi đã hết. */
public record IndexPage<T, K>(List<T> items, K next) {}
