package vt.voyager.place_service.application.dto;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.value.UserId;

/** Ảnh sắp ghi và link tải lên tương ứng, đúng thứ tự đã khai. */
public record PreparedUploads(
    UserId owner, List<ReviewPhoto> photos, List<URI> uploadUrls, Instant expiresAt) {}
