package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.user_service.domain.aggregate.UploadTicket;

public interface UploadTicketRepository extends Repository<UploadTicket> {
  Optional<UploadTicket> findById(UUID ticketId);

  void save(UploadTicket ticket);
}
