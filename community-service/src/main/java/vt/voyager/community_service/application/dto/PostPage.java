package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.PostPosition;

/** {@code next} trống là hết danh sách. Trang ngắn, kể cả rỗng, vẫn có thể còn trang sau. */
public record PostPage(List<PostView> items, PostPosition next) {}
