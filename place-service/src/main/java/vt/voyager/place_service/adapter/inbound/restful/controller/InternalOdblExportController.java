package vt.voyager.place_service.adapter.inbound.restful.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;
import vt.voyager.place_service.domain.value.OdblRecord;
import vt.voyager.place_service.domain.value.OpeningPeriod;

/**
 * ODbL Export (FR-013, ADR-013): NDJSON, dòng đầu là giấy phép, mỗi dòng sau là một Place với các
 * trường nguồn {@code OSM}. Chỉ gọi thẳng tới place-service với token nội bộ (ADR-015).
 */
@RestController
public class InternalOdblExportController {
  static final MediaType NDJSON = MediaType.parseMediaType("application/x-ndjson");
  private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  private final IngestFacade facade;
  private final Clock clock;
  private final JsonMapper json = JsonMapper.builder().build();

  public InternalOdblExportController(IngestFacade facade, Clock clock) {
    this.facade = facade;
    this.clock = clock;
  }

  @GetMapping("/internal/odbl-export")
  ResponseEntity<StreamingResponseBody> export() {
    var now = clock.instant();
    String file = "voyager-osm-odbl-" + DateTimeFormatter.BASIC_ISO_DATE.format(now.atZone(VIETNAM).toLocalDate()) + ".ndjson";
    var header = new LinkedHashMap<String, Object>();
    header.put("license", "ODbL-1.0");
    header.put("licenseUrl", "https://opendatacommons.org/licenses/odbl/1-0/");
    header.put("attribution", "© OpenStreetMap contributors");
    header.put("generatedAt", now.toString());
    StreamingResponseBody body =
        out -> {
          line(out, header);
          try {
            facade.exportOdbl(record -> line(out, row(record)));
          } catch (UncheckedIOException e) {
            throw e.getCause();
          }
        };
    return ResponseEntity.ok()
        .contentType(NDJSON)
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"")
        .body(body);
  }

  private void line(OutputStream out, Map<String, Object> value) {
    try {
      out.write(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8));
      out.write('\n');
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Map<String, Object> row(OdblRecord record) {
    var fields = new LinkedHashMap<String, Object>();
    if (record.name() != null) {
      fields.put("name", record.name());
    }
    if (record.address() != null) {
      fields.put("address", record.address());
    }
    if (record.coordinates() != null) {
      fields.put(
          "coordinates",
          Map.of("lat", record.coordinates().latitude(), "lon", record.coordinates().longitude()));
    }
    if (!record.openingHours().isEmpty()) {
      fields.put("openingHours", record.openingHours().stream().map(InternalOdblExportController::period).toList());
    }
    if (record.website() != null) {
      fields.put("website", record.website());
    }
    if (!record.categories().isEmpty()) {
      fields.put("categories", List.copyOf(record.categories().stream().map(Enum::name).toList()));
    }
    var row = new LinkedHashMap<String, Object>();
    row.put("placeId", record.placeId().toString());
    row.put("osmRef", record.osmRef());
    row.put("fields", fields);
    return row;
  }

  private static Map<String, Object> period(OpeningPeriod period) {
    var value = new LinkedHashMap<String, Object>();
    value.put("dayOfWeek", period.dayOfWeek());
    value.put("allDay", period.allDay());
    if (!period.allDay()) {
      value.put("opens", period.opens().toString());
      value.put("closes", period.closes().toString());
    }
    return value;
  }
}
