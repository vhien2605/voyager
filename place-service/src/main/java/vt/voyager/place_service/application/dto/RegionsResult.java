package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.Destination;
import vt.voyager.place_service.domain.value.Province;

/** Mọi Province và mọi Destination (ADR-030 của trip-core). */
public record RegionsResult(List<Province> provinces, List<Destination> destinations) {}
