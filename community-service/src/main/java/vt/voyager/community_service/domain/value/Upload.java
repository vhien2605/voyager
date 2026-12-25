package vt.voyager.community_service.domain.value;

import java.util.UUID;

/** Một file đang chờ tải lên: khoá của nó trong kho và điều đã khai, ký vào link. */
public record Upload(UUID attachmentId, String objectKey, String contentType, long size) {}
