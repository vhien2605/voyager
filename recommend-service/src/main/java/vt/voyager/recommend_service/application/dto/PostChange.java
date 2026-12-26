package vt.voyager.recommend_service.application.dto;

import java.util.UUID;

/** {@code removedVersion} chỉ có ở event được phép xoá bản sao. */
public record PostChange(UUID postId, Long removedVersion) {}
