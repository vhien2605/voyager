package vt.voyager.place_service.domain.value;

/** Nguồn của một Photo Candidate; thứ tự khai báo là thứ tự xử lý (ADR-019, RULE-17). */
public enum PhotoCandidateSource {
  CURATED,
  WIKIDATA_P18,
  OSM_TAG,
  COMMONS_CATEGORY
}
