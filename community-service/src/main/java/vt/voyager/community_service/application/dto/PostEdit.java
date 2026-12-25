package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.MarkedText;
import java.util.UUID;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.Viewer;

/** Kết quả bước ngoài giao dịch của việc sửa: chữ và mức xem đã kiểm, chờ ghi vào bài. */
public record PostEdit(
    Viewer viewer,
    UUID postId,
    String text,
    PostVisibility visibility,
    MarkedText marked,
    FileChange files) {}
