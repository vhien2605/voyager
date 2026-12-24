package vt.voyager.user_service.adapter.outbound.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaUploadTicket;

public interface SpringDataUploadTicketRepository extends JpaRepository<JpaUploadTicket, UUID> {}
