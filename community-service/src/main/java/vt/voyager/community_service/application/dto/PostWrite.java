package vt.voyager.community_service.application.dto;

import vt.voyager.community_service.domain.value.MarkedText;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

/** Kết quả bước ngoài giao dịch: bài sẽ ghi, hoặc bài đã lưu khi {@code stored}. */
public record PostWrite(
    Viewer viewer, Post post, boolean stored, MarkedText marked, FileChange files) {}
