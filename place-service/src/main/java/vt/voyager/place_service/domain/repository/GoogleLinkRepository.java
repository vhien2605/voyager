package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.value.GoogleLinkItem;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code google_place_links} (ADR-022). */
public interface GoogleLinkRepository {
  /** Tạo dòng {@code PENDING} nếu Place chưa có ref {@code GOOGLE} và chưa có dòng. */
  void enqueue(PlaceId place, Instant now);

  List<GoogleLinkItem> claimBatch(int limit, Instant now);

  /** Place đang giữ ref ({@code GOOGLE}, mã), nếu có. */
  Optional<PlaceId> ownerOf(String googlePlaceId);

  /** Gắn ref {@code GOOGLE} và đặt {@code LINKED}; {@code false} khi mã vừa bị Place khác giữ. */
  boolean link(PlaceId place, String googlePlaceId);

  void mark(PlaceId place, GoogleLinkStatus status);

  void retry(PlaceId place, int attempts, Instant nextAttemptAt, String error);

  void fail(PlaceId place, int attempts, String error);
}
