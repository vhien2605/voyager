package vt.voyager.community_service.application.dto;

import java.util.UUID;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.Viewer;

/** Lượt đã qua các kiểm tra ngoài giao dịch; {@code kind} trống là bỏ cảm xúc. */
public record ReactionDraft(Viewer viewer, UUID postId, ReactionKind kind) {}
