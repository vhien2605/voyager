package vt.voyager.trip_service.adapter.inbound.facade;

import org.springframework.stereotype.Component;
import vt.voyager.trip_service.application.usecase.PlaceSnapshotRefreshUseCase;

/** Cửa của job làm mới Place Snapshot vào tầng application. */
@Component
public class PlaceRefreshFacade {
  /** Số Place đã cập nhật, đã đánh dấu không còn, và bỏ qua vì place-service lỗi. */
  public record Outcome(int refreshed, int missing, int failed) {
    public boolean any() {
      return refreshed + missing + failed > 0;
    }
  }

  private final PlaceSnapshotRefreshUseCase refresh;

  public PlaceRefreshFacade(PlaceSnapshotRefreshUseCase refresh) {
    this.refresh = refresh;
  }

  public Outcome refresh() {
    var result = refresh.refresh();
    return new Outcome(result.refreshed(), result.missing(), result.failed());
  }
}
