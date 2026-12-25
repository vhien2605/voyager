package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PeopleResponse;
import vt.voyager.community_service.application.port.inbound.PostPeoplePort;

@Component
@RequiredArgsConstructor
public class PostPeopleFacade {
  private final PostPeoplePort people;

  public PeopleResponse suggest(UUID me, boolean moderator, UUID post, String q) {
    return new PeopleResponse(
        people.suggest(me, moderator, post, q).stream().map(MessageFacade::person).toList());
  }
}
