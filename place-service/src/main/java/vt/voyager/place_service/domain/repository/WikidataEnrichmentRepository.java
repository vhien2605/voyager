package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.place_service.domain.value.EnrichmentItem;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code wikidata_enrichment} và hai lệnh ghi mà Wikidata Enrichment được phép (ADR-016). */
public interface WikidataEnrichmentRepository {
  /**
   * Thêm dòng {@code PENDING} khi Place có ref {@code WIKIDATA} (place-coverage: để đọc P18, P373 cả
   * cho Place đã đủ tên và mô tả; phần text vẫn theo RULE-01). Dòng đã có (kể cả {@code DONE}) thì
   * giữ nguyên.
   */
  void enqueueIfNeeded(PlaceId id, Instant now);

  /** Số Place do Ingest Run {@code runId} tạo hoặc gộp đang có dòng trong hàng (counter {@code enriched}). */
  long countForRun(UUID runId);

  /** Tối đa {@code limit} dòng {@code PENDING} có {@code next_attempt_at <= now}, cũ nhất trước. */
  List<EnrichmentItem> claimBatch(int limit, Instant now);

  /** Ghi mô tả khi Place chưa có mô tả, nguồn {@code WIKIDATA}. */
  void fillDescription(PlaceId id, String description);

  /** Đổi tên, nguồn {@code WIKIDATA}. */
  void rename(PlaceId id, String name);

  void markDone(PlaceId id);

  void markRetry(PlaceId id, int attempts, Instant nextAttemptAt, String error);

  void markFailed(PlaceId id, int attempts, String error);
}
