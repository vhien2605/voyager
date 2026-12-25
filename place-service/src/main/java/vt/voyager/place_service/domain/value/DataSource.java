package vt.voyager.place_service.domain.value;

/** Nguồn của một trường của Place (ADR-013). Không có dòng nguồn nghĩa là {@code SEED}. */
public enum DataSource {
  SEED,
  OSM,
  WIKIDATA
}
