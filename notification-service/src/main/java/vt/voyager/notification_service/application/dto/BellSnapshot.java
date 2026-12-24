package vt.voyager.notification_service.application.dto;

import java.util.List;

/** Các dòng được hỏi (còn hiện được) và số chưa đọc, đọc cùng một lượt. */
public record BellSnapshot(List<BellResult.Line> lines, int unread) {}
