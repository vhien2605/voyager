package vt.voyager.media_worker.adapter.outbound.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vt.voyager.media_worker.adapter.outbound.persistence.jpa.entity.JpaMediaAsset;

public interface SpringDataMediaAssetRepository extends JpaRepository<JpaMediaAsset, UUID> {

  @Modifying
  @Query(
      value =
          "insert into media_processing_jobs (owner_id, request_seq) values (:owner, :seq)"
              + " on conflict do nothing",
      nativeQuery = true)
  int insertJob(@Param("owner") UUID ownerId, @Param("seq") long requestSeq);

  @Query(
      value =
          "select exists(select 1 from media_processing_jobs"
              + " where owner_id = :owner and request_seq = :seq)",
      nativeQuery = true)
  boolean hasJob(@Param("owner") UUID ownerId, @Param("seq") long requestSeq);
}
