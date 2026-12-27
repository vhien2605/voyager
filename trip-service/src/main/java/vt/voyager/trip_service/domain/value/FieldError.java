package vt.voyager.trip_service.domain.value;

/** Một lỗi kiểm dữ liệu: tên trường và mã lỗi (SIZE, RANGE, …). */
public record FieldError(String field, String code) {}
