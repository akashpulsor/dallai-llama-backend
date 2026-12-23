package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.Guest;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GuestRepository extends JpaRepository<Guest, UUID> {
    List<Guest> findByInvitationIdOrderByCreatedAtAsc(UUID invitationId);

    Optional<Guest> findByInvitationIdAndToken(UUID invitationId, String token);

    boolean existsByToken(String token);

    long countByInvitationId(UUID invitationId);
}
