package vt.voyager.trip_service.application.dto;

/** Kết quả một lần làm mới: số Place đã cập nhật, đã đánh dấu không còn, và bỏ qua vì lỗi. */
public record RefreshResult(int refreshed, int missing, int failed) {}
