package vt.voyager.recommend_service.adapter.inbound.facade;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchPeopleRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchPeopleResponse;
import vt.voyager.recommend_service.application.dto.PeopleQuery;
import vt.voyager.recommend_service.application.port.inbound.PersonSearchPort;
import vt.voyager.recommend_service.domain.value.NamePiece;

@Component
@RequiredArgsConstructor
public class PersonSearchFacade {
  private final PersonSearchPort people;

  public SearchPeopleResponse search(SearchPeopleRequest request) {
    return new SearchPeopleResponse(
        people.search(
            new PeopleQuery(
                NamePiece.of(request.text()),
                request.excludedUserIds(),
                request.from(),
                request.size())));
  }
}
