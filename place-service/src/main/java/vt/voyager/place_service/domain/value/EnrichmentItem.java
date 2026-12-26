package vt.voyager.place_service.domain.value;

import java.util.Objects;

/**
 * Một dòng {@code PENDING} của hàng đợi Wikidata Enrichment cùng trạng thái Place mà RULE-01 cần:
 * tên hiện tại, đã có mô tả chưa, nguồn của tên ({@code null} khi là trường seed).
 */
public record EnrichmentItem(
    PlaceId placeId,
    String qid,
    int attempts,
    String name,
    boolean hasDescription,
    DataSource nameSource) {
  public EnrichmentItem {
    Objects.requireNonNull(placeId);
    Objects.requireNonNull(qid);
    Objects.requireNonNull(name);
  }

  /** Tên do OSM ghi và chưa có dấu tiếng Việt (chỉ gồm ký tự ASCII) thì được đổi theo Wikidata. */
  public boolean nameMayBeReplaced() {
    return nameSource == DataSource.OSM && name.chars().allMatch(c -> c < 128);
  }
}
