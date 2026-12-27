package vt.voyager.trip_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Trip Member: một User trong Trip với một Trip Role. */
public record TripMember(UUID userId, TripRole role, Instant joinedAt) {}
