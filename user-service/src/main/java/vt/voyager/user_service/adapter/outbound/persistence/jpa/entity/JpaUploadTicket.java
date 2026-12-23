package vt.voyager.user_service.adapter.outbound.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "upload_tickets")
@Getter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JpaUploadTicket {
  @Id
  @Column(name = "ticket_id")
  private UUID ticketId;

  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "content_type")
  private String contentType;

  @Column(name = "content_length")
  private long contentLength;

  @Column(name = "object_key")
  private String objectKey;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "confirmed_seq")
  private Long confirmedSeq;
}
