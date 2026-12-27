package vt.voyager.trip_service.adapter.inbound.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/** Đọc {@code ActivityPatch} và {@code ActivityInput}: kiểu sai là 400, vắng hoặc null là không đổi. */
class ItineraryFacadeParsingTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private static JsonNode node(String json) {
    return JSON.readTree(json);
  }

  @Test
  void integerAcceptsWholeNumbersOnly() {
    assertThat(ItineraryFacade.integer(node("{}"), "position")).isNull();
    assertThat(ItineraryFacade.integer(node("{\"position\":null}"), "position")).isNull();
    assertThat(ItineraryFacade.integer(node("{\"position\":3}"), "position")).isEqualTo(3);
    for (String bad : new String[] {"\"3\"", "1.5", "99999999999"}) {
      assertThatThrownBy(() -> ItineraryFacade.integer(node("{\"position\":" + bad + "}"), "position"))
          .isInstanceOf(InvalidInputException.class);
    }
  }

  @Test
  void textAndBooleanCheckTheirTypes() {
    assertThat(ItineraryFacade.text(node("{\"note\":null}"), "note")).isNull();
    assertThat(ItineraryFacade.text(node("{\"note\":\"a\"}"), "note")).isEqualTo("a");
    assertThatThrownBy(() -> ItineraryFacade.text(node("{\"note\":1}"), "note"))
        .isInstanceOf(InvalidInputException.class);
    assertThat(ItineraryFacade.bool(node("{}"), "clearTime")).isFalse();
    assertThat(ItineraryFacade.bool(node("{\"clearTime\":null}"), "clearTime")).isFalse();
    assertThat(ItineraryFacade.bool(node("{\"clearTime\":true}"), "clearTime")).isTrue();
    assertThatThrownBy(() -> ItineraryFacade.bool(node("{\"clearTime\":\"yes\"}"), "clearTime"))
        .isInstanceOf(InvalidInputException.class);
  }

  @Test
  void uuidAndTime() {
    assertThat(ItineraryFacade.uuid("placeId", " ")).isNull();
    var id = UUID.randomUUID();
    assertThat(ItineraryFacade.uuid("placeId", id.toString())).isEqualTo(id);
    assertThatThrownBy(() -> ItineraryFacade.uuid("placeId", "abc"))
        .isInstanceOf(InvalidInputException.class);
    assertThat(ItineraryFacade.time("startTime", "")).isNull();
    assertThat(ItineraryFacade.time("startTime", "07:05")).isEqualTo(LocalTime.of(7, 5));
    assertThat(ItineraryFacade.text((LocalTime) null)).isNull();
  }

  @Test
  void patchBodyMustBeAnObject() {
    var facade = new ItineraryFacade(null);
    var trip = UUID.randomUUID();
    assertThatThrownBy(() -> facade.update(UUID.randomUUID(), trip, trip, 1, null))
        .isInstanceOf(InvalidInputException.class);
    assertThatThrownBy(() -> facade.update(UUID.randomUUID(), trip, trip, 1, node("[1]")))
        .isInstanceOf(InvalidInputException.class);
  }
}
