package vt.voyager.place_service.adapter.inbound.restful;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vt.voyager.place_service.adapter.inbound.facade.PlaceQueryFacade;
import vt.voyager.place_service.adapter.inbound.restful.controller.PlaceController;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * TC-003, phần Place ID và phương thức ghi. Các hàng về q, category, area, openNow, page, size
 * thuộc TASK-004 và TASK-005.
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
  }
}
