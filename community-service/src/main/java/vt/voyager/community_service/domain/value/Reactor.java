package vt.voyager.community_service.domain.value;

/** Một người đã bày tỏ; {@code at} là lúc bày tỏ lần đầu, đổi loại không đổi giờ. */
public record Reactor(UserId user, ReactionKind kind, java.time.Instant at) {}
