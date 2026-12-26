package vt.voyager.place_service.domain.value;

import java.util.Objects;

/** Candidate đã lưu, kèm {@code nameKey} do DB tính bằng {@code fold_text}. */
public record StoredCandidate(IngestCandidate candidate, String nameKey) {
  public StoredCandidate {
    Objects.requireNonNull(candidate);
    Objects.requireNonNull(nameKey);
  }
}
