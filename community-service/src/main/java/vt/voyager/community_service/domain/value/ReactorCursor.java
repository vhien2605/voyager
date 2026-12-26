package vt.voyager.community_service.domain.value;

import java.time.Instant;

/** Người cuối của trang trước. */
public record ReactorCursor(Instant at, UserId user) {}
