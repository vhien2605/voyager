package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.CommentCursor;

/** {@code next} trống là hết. */
public record CommentPage(List<CommentView> items, CommentCursor next) {}
