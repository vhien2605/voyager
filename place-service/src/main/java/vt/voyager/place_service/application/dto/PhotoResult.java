package vt.voyager.place_service.application.dto;

import java.net.URI;

/** Ảnh CC kèm ghi công, với URL công khai của hai cỡ. */
public record PhotoResult(
    URI thumbnailUrl,
    URI displayUrl,
    String author,
    String license,
    String licenseUrl,
    String sourceUrl,
    String source) {}
