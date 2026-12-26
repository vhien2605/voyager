package vt.voyager.recommend_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.application.port.inbound.PersonSyncPort;

@Component
@RequiredArgsConstructor
public class PersonSyncFacade {
  private final PersonSyncPort people;

  public void refresh(List<UUID> ids) {
    people.refresh(ids);
  }

  public void requestReread() {
    people.requestReread();
  }

  public int reconcile() {
    return people.reconcile();
  }
}
