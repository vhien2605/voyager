package vt.voyager.place_service.domain.value;

import java.util.List;

public record CandidatePage(List<CandidateReport> items, int page, int size, long total) {
  public CandidatePage {
    items = List.copyOf(items);
  }
}
