package vt.voyager.place_service.application.dto;

import java.time.LocalDate;
import java.util.List;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.DayHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RatingSummary;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.TicketPrice;

/** Chi tiết một Place cho client. Ảnh nhà cung cấp được thêm ở TASK-007. */
public record PlaceDetailResult(
    PlaceId id,
    String name,
    String description,
    Region region,
    String address,
    List<PlaceCategory> categories,
    Coordinates coordinates,
    boolean openingHoursKnown,
    List<DayHours> openingDays,
    TicketPrice ticketPrice,
    Integer suggestedDurationMinutes,
    LocalDate dataUpdatedOn,
    List<PhotoResult> photos,
    boolean providerPhotosAvailable,
    String website,
    List<DataSource> dataSources,
    RatingSummary rating) {}
