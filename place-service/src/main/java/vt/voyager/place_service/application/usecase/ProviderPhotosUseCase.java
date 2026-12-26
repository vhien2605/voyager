package vt.voyager.place_service.application.usecase;

import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import vt.voyager.place_service.application.dto.ProviderPhotoResult;
import vt.voyager.place_service.application.port.inbound.ProviderPhotoPort;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.port.ProviderPhotoQuota;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ProviderPhoto;
import vt.voyager.place_service.domain.value.ProviderReference;

/**
 * FR-011, FR-012: không đủ điều kiện, hết quota, lỗi hay quá hạn đều cho danh sách rỗng, để trang
 * chi tiết không bao giờ hỏng vì provider. Quota đã giữ không được hoàn lại (03-design.md).
 */
public class ProviderPhotosUseCase implements ProviderPhotoPort {
  static final int MAX_PHOTOS = 3;
  /** Một lời gọi chi tiết Place và tối đa ba lời gọi media. */
  static final int CALLS_PER_VIEW = 1 + MAX_PHOTOS;

  private final PlaceRepository places;
  private final ProviderPhotoSource source;
  private final ProviderPhotoQuota quota;
  private final Clock clock;
  private final System.Logger log;
  private final Duration deadline;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
  private final AtomicReference<YearMonth> warnedFor = new AtomicReference<>();
  private final Set<PlaceCategory> categories;

  public ProviderPhotosUseCase(
      PlaceRepository places,
      ProviderPhotoSource source,
      ProviderPhotoQuota quota,
      Clock clock,
      System.Logger log,
      Duration deadline) {
    this(places, source, quota, clock, log, deadline, EnumSet.allOf(PlaceCategory.class));
  }

  public ProviderPhotosUseCase(
      PlaceRepository places,
      ProviderPhotoSource source,
      ProviderPhotoQuota quota,
      Clock clock,
      System.Logger log,
      Duration deadline,
      Set<PlaceCategory> categories) {
    this.categories = Set.copyOf(categories);
    this.places = places;
    this.source = source;
    this.quota = quota;
    this.clock = clock;
    this.log = log;
    this.deadline = deadline;
  }

  @Override
  public List<ProviderPhotoResult> providerPhotos(PlaceId id) {
    var place = places.findById(id).orElseThrow(PlaceNotFoundException::new);
    if (!place.providerPhotosEligible(categories) || !source.enabled()) {
      return List.of();
    }
    YearMonth month = YearMonth.from(clock.instant().atZone(ZoneOffset.UTC));
    if (!quota.tryReserve(month, CALLS_PER_VIEW)) {
      if (!month.equals(warnedFor.getAndSet(month))) {
        log.log(Level.WARNING, "Hết quota ảnh provider của tháng {0}; trang dùng ảnh mặc định", month);
      }
      return List.of();
    }
    String externalId = place.externalId(ProviderReference.GOOGLE);
    Future<List<ProviderPhoto>> call = executor.submit(() -> source.fetch(externalId, MAX_PHOTOS));
    try {
      return call.get(deadline.toMillis(), TimeUnit.MILLISECONDS).stream()
          .limit(MAX_PHOTOS)
          .map(ProviderPhotosUseCase::result)
          .toList();
    } catch (TimeoutException e) {
      call.cancel(true);
      log.log(Level.INFO, "Ảnh provider quá hạn {0} ms", deadline.toMillis());
    } catch (ExecutionException e) {
      log.log(Level.INFO, "Ảnh provider lỗi: {0}", e.getCause().getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return List.of();
  }

  private static ProviderPhotoResult result(ProviderPhoto photo) {
    return new ProviderPhotoResult(
        photo.url(),
        photo.widthPx(),
        photo.heightPx(),
        photo.attributions().stream()
            .map(a -> new ProviderPhotoResult.Attribution(a.displayName(), a.uri()))
            .toList());
  }
}
