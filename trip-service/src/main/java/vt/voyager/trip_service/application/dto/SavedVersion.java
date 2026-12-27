package vt.voyager.trip_service.application.dto;

/** Kết quả của lệnh lưu phiên bản: phiên bản mới và Revision mới của Trip (cho ETag). */
public record SavedVersion(VersionSummary summary, long revision) {}
