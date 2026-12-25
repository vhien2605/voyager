package vt.voyager.place_service.adapter.inbound.restful.dto.request;

/** Body của POST /internal/ingest-runs. */
public record StartIngestRunRequest(String province) {}
