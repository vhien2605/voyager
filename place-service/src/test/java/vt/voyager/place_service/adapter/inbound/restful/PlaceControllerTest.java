package vt.voyager.place_service.adapter.inbound.restful;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vt.voyager.place_service.adapter.inbound.facade.PlaceQueryFacade;
import vt.voyager.place_service.adapter.inbound.restful.controller.PlaceController;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlacePageResponse;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * TC-003: Place ID, phương thức ghi, {@code q}, {@code page} và {@code size}. Các hàng về
 * category, area, openNow thuộc TASK-005.
 */
@WebMvcTest(PlaceController.class)
class PlaceControllerTest {

  static final UUID ID = UUID.fromString("7e570000-0000-4000-8000-0000000000a1");

  @Autowired MockMvc mvc;
  @MockitoBean PlaceQueryFacade facade;

  @Test
  void malformedPlaceIdsAreRejectedBeforeTheFacade() throws Exception {
    for (String raw : new String[] {"abc", "7e5700000000400080000000000000a1"}) {
      mvc.perform(get("/api/places/" + raw))
          .andExpect(status().isBadRequest())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.title").exists())
          .andExpect(jsonPath("$.code").value("INVALID_PLACE_ID"))
          .andExpect(jsonPath("$.trace").doesNotExist());
    }
    verify(facade, never()).detail(any());
  }

  @Test
  void upperCaseUuidReachesTheFacadeAsTheSameId() throws Exception {
    given(facade.detail(new PlaceId(ID))).willThrow(new PlaceNotFoundException());

    mvc.perform(get("/api/places/" + ID.toString().toUpperCase()))
        .andExpect(status().isNotFound());

    verify(facade).detail(new PlaceId(ID));
  }

  @Test
  void missingPlaceIsNotFoundProblem() throws Exception {
    given(facade.detail(any())).willThrow(new PlaceNotFoundException());

    mvc.perform(get("/api/places/" + ID))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.code").value("PLACE_NOT_FOUND"));
  }

  @Test
  void writesAreMethodNotAllowed() throws Exception {
    mvc.perform(post("/api/places")).andExpect(status().isMethodNotAllowed());
    mvc.perform(post("/api/places/" + ID)).andExpect(status().isMethodNotAllowed());
    verify(facade, never()).detail(any());
    verify(facade, never()).search(any());
  }

  @Test
  void keywordOfOneHundredCharactersIsAccepted() throws Exception {
    given(facade.search(any())).willReturn(emptyPage());

    mvc.perform(get("/api/places").param("q", "a".repeat(100)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isArray())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.total").value(0));

    assertThat(captured().query()).isEqualTo("a".repeat(100));
  }

  @Test
  void keywordOfOneHundredAndOneCharactersIsInvalidQuery() throws Exception {
    mvc.perform(get("/api/places").param("q", "a".repeat(101)))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.title").exists())
        .andExpect(jsonPath("$.code").value("INVALID_QUERY"));
    verify(facade, never()).search(any());
  }

  @Test
  void oneCharacterKeywordIsDropped() throws Exception {
    given(facade.search(any())).willReturn(emptyPage());

    mvc.perform(get("/api/places").param("q", " a ")).andExpect(status().isOk());

    assertThat(captured().query()).isNull();
  }

  @Test
  void pageAndSizeReachTheFacade() throws Exception {
    given(facade.search(any())).willReturn(emptyPage());

    mvc.perform(get("/api/places").param("page", "2").param("size", "50"))
        .andExpect(status().isOk());

    var criteria = captured();
    assertThat(criteria.page()).isEqualTo(2);
    assertThat(criteria.size()).isEqualTo(50);
  }

  @Test
  void badPagingIsInvalidPage() throws Exception {
    String[][] bad = {{"page", "-1"}, {"size", "0"}, {"size", "51"}, {"size", "abc"}};
    for (String[] param : bad) {
      mvc.perform(get("/api/places").param(param[0], param[1]))
          .andExpect(status().isBadRequest())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.code").value("INVALID_PAGE"));
    }
    verify(facade, never()).search(any());
  }

  private PlaceSearchCriteria captured() {
    var captor = ArgumentCaptor.forClass(PlaceSearchCriteria.class);
    verify(facade).search(captor.capture());
    return captor.getValue();
  }

  private static PlacePageResponse emptyPage() {
    return new PlacePageResponse(List.of(), 0, 20, 0);
  }
}
