package vt.voyager.messaging_service.application.dto;

import java.util.List;
import vt.voyager.messaging_service.domain.value.GalleryCursor;

/** {@code next} null là hết. */
public record Gallery(List<GalleryItem> items, GalleryCursor next) {}
