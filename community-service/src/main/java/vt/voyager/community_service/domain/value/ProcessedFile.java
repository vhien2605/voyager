package vt.voyager.community_service.domain.value;

import java.util.UUID;

/** File đã xử lý xong; kích thước hay thời lượng không áp dụng cho loại đó thì null. */
public record ProcessedFile(UUID assetId, Integer width, Integer height, Integer durationMs) {}
