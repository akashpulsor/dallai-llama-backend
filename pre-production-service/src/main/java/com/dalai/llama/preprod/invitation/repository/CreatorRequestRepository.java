package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CreatorRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreatorRequestRepository extends JpaRepository<CreatorRequest, UUID> {
    List<CreatorRequest> findByStatusOrderByCreatedAtAsc(CreatorRequestStatus status);

    Optional<CreatorRequest> findFirstByInvitationIdOrderByCreatedAtDesc(UUID invitationId);

    Optional<CreatorRequest> findByInvitationIdAndStatus(UUID invitationId, CreatorRequestStatus status);

    /** Only one creator wins an open request: 1 if this call took it, 0 if someone was faster. */
    @Modifying
    @Query("update CreatorRequest r set r.status = com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus.TAKEN, "
            + "r.takenByAccountId = :account, r.takenAt = :at "
            + "where r.id = :id and r.status = com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus.OPEN")
    int take(@Param("id") UUID id, @Param("account") UUID account, @Param("at") OffsetDateTime at);
}
