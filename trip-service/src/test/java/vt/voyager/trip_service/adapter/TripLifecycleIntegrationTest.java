package vt.voyager.trip_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.trip_service.adapter.inbound.scheduler.TripLifecycleJob;

/** TC-005 bước 2–7, FR-005: chuyển trạng thái thủ công và job theo ngày (ADR-037). */
class TripLifecycleIntegrationTest extends ApiTestSupport {
  private static final String DATED =
      "{\"name\":\"Đà Nẵng\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}";

  @Autowired TripLifecycleJob job;

  @AfterEach
  void resetClock() {
    CLOCK.reset();
  }

  private String status(UUID trip) {
    return jdbc.queryForObject("select status from trips where id = ?", String.class, trip);
  }

  private java.net.http.HttpResponse<String> change(UUID trip, Person who, String target) {
    return call(
        "POST",
        "/api/trips/" + trip + "/status",
        who,
        "{\"target\":\"" + target + "\"}",
        "\"" + revision(trip) + "\"");
  }

  @Test
  void ownerMovesBetweenDraftPlanningAndConfirmed() {
    var owner = person();
    var trip = createTrip(owner, DATED);

    var planning = change(trip, owner, "PLANNING");
    assertThat(planning.statusCode()).isEqualTo(200);
    assertThat(body(planning).path("status").asString()).isEqualTo("PLANNING");
    assertThat(etag(planning)).isEqualTo("\"2\"");
    assertThat(change(trip, owner, "DRAFT").statusCode()).isEqualTo(200);

    var skip = change(trip, owner, "CONFIRMED");
    assertThat(skip.statusCode()).isEqualTo(409);
    assertThat(code(skip)).isEqualTo("INVALID_TRANSITION");
    assertThat(revision(trip)).isEqualTo(3);

    change(trip, owner, "PLANNING");
    addActivity(trip, 1);
    assertThat(change(trip, owner, "CONFIRMED").statusCode()).isEqualTo(200);
    assertThat(change(trip, owner, "PLANNING").statusCode()).isEqualTo(200);
    assertThat(status(trip)).isEqualTo("PLANNING");
  }

  @Test
  void confirmingListsWhatIsMissing() {
    var owner = person();
    var bare = createTrip(owner);
    setStatus(bare, "PLANNING");
    var none = change(bare, owner, "CONFIRMED");
    assertThat(none.statusCode()).isEqualTo(409);
    assertThat(code(none)).isEqualTo("CONFIRM_REQUIREMENTS");
    assertThat(body(none).path("missing").toString()).isEqualTo("[\"DATES\",\"SCHEDULED_ACTIVITY\"]");

    var dated = createTrip(owner, DATED);
    setStatus(dated, "PLANNING");
    addActivity(dated, null);
    var unscheduled = change(dated, owner, "CONFIRMED");
    assertThat(body(unscheduled).path("missing").toString()).isEqualTo("[\"SCHEDULED_ACTIVITY\"]");
    assertThat(revision(dated)).isEqualTo(1);
  }

  @Test
  void onlyTheOwnerChangesStatusAndFinishedTripsStay() {
    var owner = person();
    var editor = person();
    var trip = createTrip(owner, DATED);
    addMember(trip, editor, "EDITOR");

    assertThat(change(trip, editor, "PLANNING").statusCode()).isEqualTo(403);
    setStatus(trip, "IN_PROGRESS");
    assertThat(change(trip, owner, "CANCELLED").statusCode()).isEqualTo(200);
    setStatus(trip, "COMPLETED");
    var completed = change(trip, owner, "CANCELLED");
    assertThat(completed.statusCode()).isEqualTo(409);
    assertThat(code(completed)).isEqualTo("INVALID_TRANSITION");
    // Đích do job đặt không chọn tay được.
    setStatus(trip, "CONFIRMED");
    assertThat(code(change(trip, owner, "COMPLETED"))).isEqualTo("INVALID_TRANSITION");
    assertThat(code(change(trip, owner, "SOMEDAY"))).isEqualTo("VALIDATION");
  }

  @Test
  void statusNeedsIfMatch() {
    var owner = person();
    var trip = createTrip(owner);
    var response =
        call("POST", "/api/trips/" + trip + "/status", owner, "{\"target\":\"PLANNING\"}");
    assertThat(response.statusCode()).isEqualTo(428);
  }

  @Test
  void jobStartsAndEndsTripsByVietnamDate() {
    var trip = createTrip(person(), DATED);
    setStatus(trip, "CONFIRMED");

    CLOCK.pin(Instant.parse("2027-02-28T16:59:00Z"));
    job.run();
    assertThat(status(trip)).isEqualTo("CONFIRMED");

    CLOCK.pin(Instant.parse("2027-02-28T17:00:00Z"));
    job.run();
    assertThat(status(trip)).isEqualTo("IN_PROGRESS");
    assertThat(revision(trip)).isEqualTo(2);

    CLOCK.pin(Instant.parse("2027-03-03T16:59:00Z"));
    job.run();
    assertThat(status(trip)).isEqualTo("IN_PROGRESS");

    CLOCK.pin(Instant.parse("2027-03-03T17:00:00Z"));
    job.run();
    assertThat(status(trip)).isEqualTo("COMPLETED");
    assertThat(revision(trip)).isEqualTo(3);
    job.run();
    assertThat(revision(trip)).isEqualTo(3);
  }

  @Test
  void lateJobCompletesDirectlyAndOneDayTripsWork() {
    var late = createTrip(person(), DATED);
    setStatus(late, "CONFIRMED");
    var oneDay =
        createTrip(
            person(), "{\"name\":\"Một ngày\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-01\"}");
    setStatus(oneDay, "CONFIRMED");

    CLOCK.pin(Instant.parse("2027-02-28T17:00:00Z"));
    job.run();
    assertThat(status(oneDay)).isEqualTo("IN_PROGRESS");
    CLOCK.pin(Instant.parse("2027-03-01T17:00:00Z"));
    job.run();
    assertThat(status(oneDay)).isEqualTo("COMPLETED");

    setStatus(late, "CONFIRMED");
    CLOCK.pin(Instant.parse("2027-03-10T00:00:00Z"));
    job.run();
    assertThat(status(late)).isEqualTo("COMPLETED");
  }

  @Test
  void parallelJobsMoveEachTripOnce() throws Exception {
    var trip = createTrip(person(), DATED);
    setStatus(trip, "CONFIRMED");
    CLOCK.pin(Instant.parse("2027-03-10T00:00:00Z"));
    var barrier = new CyclicBarrier(2);
    Runnable both =
        () -> {
          try {
            barrier.await();
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
          job.run();
        };

    CompletableFuture.allOf(CompletableFuture.runAsync(both), CompletableFuture.runAsync(both))
        .get();

    assertThat(status(trip)).isEqualTo("COMPLETED");
    assertThat(revision(trip)).isEqualTo(2);
  }
}
