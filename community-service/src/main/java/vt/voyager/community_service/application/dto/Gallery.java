package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.GalleryCursor;

/** {@code next} null là hết. */
public record Gallery(List<GalleryItem> items, GalleryCursor next) {}
