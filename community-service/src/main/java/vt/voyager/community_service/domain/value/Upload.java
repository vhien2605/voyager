package vt.voyager.community_service.domain.value;

/** Một file sắp tải lên: khoá của nó trong kho và điều đã khai, ký vào link. */
public record Upload(String objectKey, String contentType, long size) {}
