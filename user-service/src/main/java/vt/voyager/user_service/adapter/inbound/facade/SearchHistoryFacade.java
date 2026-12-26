package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.SearchHistoryResponse;
import vt.voyager.user_service.application.port.inbound.SearchHistoryPort;

@Component
@RequiredArgsConstructor
public class SearchHistoryFacade {
  private final SearchHistoryPort histories;

  @Transactional(readOnly = true)
  public SearchHistoryResponse list(UUID user) {
    return new SearchHistoryResponse(
        histories.list(user).stream()
            .map(it -> new SearchHistoryResponse.Item(it.id(), it.text(), it.searchedAt()))
            .toList());
  }

  @Transactional
  public void record(UUID user, String text) {
    histories.record(user, text);
  }

  @Transactional
  public void delete(UUID user, UUID entryId) {
    histories.delete(user, entryId);
  }

  @Transactional
  public void deleteAll(UUID user) {
    histories.deleteAll(user);
  }
}
