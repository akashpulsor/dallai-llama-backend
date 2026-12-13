package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.VideoJob;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VideoJobRepository extends JpaRepository<VideoJob, UUID> {
    /** Jobs that used up part of the included allowance (failed ones were refunded and don't count). */
    long countByInvitationIdAndStatusNot(UUID invitationId, com.dalai.llama.preprod.invitation.domain.JobStatus status);

    List<VideoJob> findByInvitationIdOrderByCreatedAtDesc(UUID invitationId);
}
