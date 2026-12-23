package vt.voyager.user_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.user_service.application.dto.PeoplePageResult;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.dto.SearchPeopleQuery;

public interface PublicProfilePort {
  PublicProfileResult view(UUID viewer, UUID target);

  PublicProfileResult viewByUsername(UUID viewer, String username);

  PeoplePageResult search(SearchPeopleQuery query);
}
