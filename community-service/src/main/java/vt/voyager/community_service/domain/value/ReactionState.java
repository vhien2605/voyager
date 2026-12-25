package vt.voyager.community_service.domain.value;

/** Số đếm của một chỗ và cảm xúc của người đang xem; {@code mine} trống khi chưa bày tỏ. */
public record ReactionState(ReactionCounts counts, ReactionKind mine) {}
