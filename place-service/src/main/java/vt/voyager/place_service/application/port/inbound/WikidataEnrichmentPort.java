package vt.voyager.place_service.application.port.inbound;

/** Một lượt Wikidata Enrichment; {@code true} khi đã gửi một lô tới WDQS. */
public interface WikidataEnrichmentPort {
  boolean runOnce();
}
