package vt.voyager.community_service.domain.value;

/** Số đếm và revision của một chỗ ngay sau khi đổi. */
public record ReactionTally(ReactionCounts counts, long revision) {}
