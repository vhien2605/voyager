package vt.voyager.place_service.domain.value;

import java.util.List;

/** Một dòng của báo cáo candidate (FR-012). */
public record CandidateReport(
    String osmRef,
    String name,
    List<PlaceCategory> categories,
    Coordinates coordinates,
    CandidateOutcome outcome,
    String reason,
    PlaceId placeId,
    List<PlaceId> matches) {
  public CandidateReport {
    categories = List.copyOf(categories);
    matches = List.copyOf(matches);
  }
}
