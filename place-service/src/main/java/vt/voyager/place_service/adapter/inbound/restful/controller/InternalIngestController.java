package vt.voyager.place_service.adapter.inbound.restful.controller;

import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.StartIngestRunRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.CandidatePageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.IngestRunResponse;

/** Lệnh nội bộ cho Ingest Run (ADR-015); chỉ gọi thẳng tới place-service, không qua gateway. */
@RestController
@RequestMapping("/internal/ingest-runs")
public class InternalIngestController {
  private final IngestFacade facade;

  public InternalIngestController(IngestFacade facade) {
    this.facade = facade;
  }

  @PostMapping
  ResponseEntity<IngestRunResponse> start(@RequestBody(required = false) StartIngestRunRequest body) {
    var run = facade.start(body == null ? null : body.province());
    return ResponseEntity.accepted()
        .location(URI.create("/internal/ingest-runs/" + run.id()))
        .body(IngestRunResponse.of(run));
  }

  @GetMapping("/{runId}")
  IngestRunResponse run(@PathVariable String runId) {
    return IngestRunResponse.of(facade.findRun(runId));
  }

  @GetMapping("/{runId}/candidates")
  CandidatePageResponse candidates(
      @PathVariable String runId,
      @RequestParam(required = false) String outcome,
      @RequestParam(required = false) String page,
      @RequestParam(required = false) String size) {
    return CandidatePageResponse.of(facade.candidates(runId, outcome, page, size));
  }
}
