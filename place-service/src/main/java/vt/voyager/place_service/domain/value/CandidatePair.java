package vt.voyager.place_service.domain.value;

/** Hai candidate cùng run có cùng tên đã fold; dùng cho luật IN_RUN (ADR-012). */
public record CandidatePair(String firstRef, Coordinates first, String secondRef, Coordinates second) {}
