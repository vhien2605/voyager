package vt.voyager.place_service.adapter.inbound.restful.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;
import vt.voyager.place_service.domain.value.PhotoCoverage;

/**
 * Báo cáo ảnh nội bộ (place-coverage FR-009). Chỉ gọi thẳng tới place-service với token nội bộ
 * (ADR 015 của place-ingest); không qua gateway.
 */
@RestController
public class InternalPhotoController {
  private final IngestFacade facade;

  public InternalPhotoController(IngestFacade facade) {
    this.facade = facade;
  }

  @GetMapping("/internal/photo-coverage")
  Map<String, Object> coverage() {
    PhotoCoverage c = facade.photoCoverage();
    var candidates = new LinkedHashMap<String, Object>();
    c.candidates().forEach((source, counts) -> candidates.put(source.name(), names(counts)));
    var google = new LinkedHashMap<String, Object>();
    google.put("enabled", c.googleEnabled());
    google.put("links", names(c.googleLinks()));
    var body = new LinkedHashMap<String, Object>();
    body.put("candidates", candidates);
    body.put("categories", names(c.categories()));
    body.put("rejected", names(c.rejected()));
    body.put(
        "curatedUnlinked",
        c.curatedUnlinked().stream()
            .map(
                u -> {
                  var row = new LinkedHashMap<String, Object>();
                  row.put("osmRef", u.osmRef());
                  row.put("fileTitle", u.fileTitle());
                  row.put("note", u.note());
                  return row;
                })
            .toList());
    body.put("google", google);
    return body;
  }

  private static Map<String, Long> names(Map<? extends Enum<?>, Long> counts) {
    var out = new LinkedHashMap<String, Long>();
    counts.forEach((k, v) -> out.put(k.name(), v));
    return out;
  }
}
