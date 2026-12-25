package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;

/** Số đếm của một chỗ và cảm xúc của người đang xem; {@code mine} trống khi chưa bày tỏ. */
public record ReactionState(ReactionCounts counts, ReactionKind mine) {}
