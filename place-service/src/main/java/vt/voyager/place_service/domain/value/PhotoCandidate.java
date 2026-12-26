package vt.voyager.place_service.domain.value;

import java.util.UUID;

/** Một Photo Candidate đang chờ xử lý: tên file Commons gắn với một Place (ADR-019). */
public record PhotoCandidate(
    UUID id,
    PlaceId placeId,
    PhotoCandidateSource source,
    CommonsFileName file,
    Integer positionHint,
    int attempts) {}
