package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaUploadTicket;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataUploadTicketRepository;
import vt.voyager.user_service.domain.aggregate.UploadTicket;
import vt.voyager.user_service.domain.repository.UploadTicketRepository;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class UploadTicketRepositoryImpl implements UploadTicketRepository {
  private final SpringDataUploadTicketRepository jpa;

  @Override
  public Optional<UploadTicket> findById(UUID ticketId) {
    return jpa.findById(ticketId)
        .map(
            it ->
                new UploadTicket(
                    it.getTicketId(),
                    new UserId(it.getUserId()),
                    it.getContentType(),
                    it.getContentLength(),
                    it.getObjectKey(),
                    it.getExpiresAt(),
                    it.getConfirmedSeq()));
  }

  @Override
  public void save(UploadTicket ticket) {
    jpa.save(
        new JpaUploadTicket(
            ticket.ticketId(),
            ticket.userId().value(),
            ticket.contentType(),
            ticket.contentLength(),
            ticket.objectKey(),
            ticket.expiresAt(),
            ticket.confirmedSeq()));
  }
}
